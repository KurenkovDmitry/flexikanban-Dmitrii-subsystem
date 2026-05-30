package app

import (
	"hash/fnv"
	"math/bits"
	"strings"
	"sync"
	"unicode"

	"moderation-service/internal/domain"
)

type termEmbedding struct {
	norm string
	hash uint64
}

type lexiconCache struct {
	hard       map[string]domain.LexiconTerm
	soft       map[string]domain.LexiconTerm
	allow      map[string]struct{}
	hardEmbeds []termEmbedding
	softEmbeds []termEmbedding
	mu         sync.RWMutex
}

func newLexiconCache() *lexiconCache {
	return &lexiconCache{
		hard:  make(map[string]domain.LexiconTerm),
		soft:  make(map[string]domain.LexiconTerm),
		allow: make(map[string]struct{}),
	}
}

func (c *lexiconCache) replaceTerms(terms []domain.LexiconTerm, allow []string) {
	c.mu.Lock()
	defer c.mu.Unlock()

	c.hard = make(map[string]domain.LexiconTerm)
	c.soft = make(map[string]domain.LexiconTerm)
	c.allow = make(map[string]struct{})
	c.hardEmbeds = c.hardEmbeds[:0]
	c.softEmbeds = c.softEmbeds[:0]

	for _, term := range terms {
		norm := term.Normalized
		if norm == "" {
			continue
		}
		switch term.Severity {
		case domain.SeverityHard:
			c.hard[norm] = term
			c.hardEmbeds = append(c.hardEmbeds, termEmbedding{norm: norm, hash: simHash(norm)})
		case domain.SeveritySoft:
			c.soft[norm] = term
			c.softEmbeds = append(c.softEmbeds, termEmbedding{norm: norm, hash: simHash(norm)})
		}
	}
	for _, term := range allow {
		norm := normalizeWord(term)
		if norm != "" {
			c.allow[norm] = struct{}{}
		}
	}
}

func (c *lexiconCache) hasHard(norm string) bool {
	c.mu.RLock()
	defer c.mu.RUnlock()
	_, ok := c.hard[norm]
	return ok
}

func (c *lexiconCache) hardNorms() []string {
	c.mu.RLock()
	defer c.mu.RUnlock()
	out := make([]string, 0, len(c.hard))
	for norm := range c.hard {
		out = append(out, norm)
	}
	return out
}

func (c *lexiconCache) hasSoft(norm string) bool {
	c.mu.RLock()
	defer c.mu.RUnlock()
	_, ok := c.soft[norm]
	return ok
}

func (c *lexiconCache) isAllowed(norm string) bool {
	c.mu.RLock()
	defer c.mu.RUnlock()
	_, ok := c.allow[norm]
	return ok
}

func (c *lexiconCache) similarityToHard(norm string) float64 {
	c.mu.RLock()
	defer c.mu.RUnlock()
	if len(c.hardEmbeds) == 0 {
		return 0
	}
	h := simHash(norm)
	best := 0.0
	for _, embed := range c.hardEmbeds {
		score := simHashSimilarity(h, embed.hash)
		if score > best {
			best = score
		}
	}
	return best
}

func (c *lexiconCache) similarityToSoft(norm string) float64 {
	c.mu.RLock()
	defer c.mu.RUnlock()
	if len(c.softEmbeds) == 0 {
		return 0
	}
	h := simHash(norm)
	best := 0.0
	for _, embed := range c.softEmbeds {
		score := simHashSimilarity(h, embed.hash)
		if score > best {
			best = score
		}
	}
	return best
}

func (c *lexiconCache) hardDeviationSimilarity(norm string) float64 {
	c.mu.RLock()
	defer c.mu.RUnlock()
	if len(c.hard) == 0 {
		return 0
	}
	word := []rune(norm)
	if len(word) < 2 {
		return 0
	}

	best := 0.0
	for hard := range c.hard {
		target := []rune(hard)
		if len(target) < 2 {
			continue
		}
		maxLen := len(word)
		if len(target) > maxLen {
			maxLen = len(target)
		}
		maxEdits := maxAllowedDeviation(maxLen)
		if absInt(len(word)-len(target)) > maxEdits {
			continue
		}
		if word[0] != target[0] {
			continue
		}
		distance := levenshteinDistanceLimited(word, target, maxEdits)
		if distance > maxEdits {
			continue
		}
		score := 1.0 - float64(distance)/float64(maxLen)
		if score > best {
			best = score
		}
	}
	return best
}

func normalizeWord(word string) string {
	if word == "" {
		return ""
	}
	lower := strings.ToLower(strings.TrimSpace(word))
	mixedScript := hasMixedLatinCyrillic(lower)
	var b []rune
	for _, r := range lower {
		if mapped, ok := leetMap[r]; ok {
			r = mapped
		}
		if mixedScript {
			if mapped, ok := latinToCyrillicConfusable[r]; ok {
				r = mapped
			}
		}
		switch r {
		case 'ё':
			r = 'е'
		case 'й':
			r = 'и'
		}
		if unicode.IsLetter(r) || unicode.IsDigit(r) {
			b = append(b, r)
		}
	}
	return collapseRepeats(string(b))
}

func hasMixedLatinCyrillic(value string) bool {
	hasLatin := false
	hasCyrillic := false
	for _, r := range value {
		if isLatinRune(r) {
			hasLatin = true
			continue
		}
		if isCyrillicRune(r) {
			hasCyrillic = true
		}
		if hasLatin && hasCyrillic {
			return true
		}
	}
	return false
}

func isLatinRune(r rune) bool {
	return r >= 'a' && r <= 'z'
}

func isCyrillicRune(r rune) bool {
	return (r >= 'а' && r <= 'я') || r == 'ё'
}

func collapseRepeats(value string) string {
	if value == "" {
		return value
	}
	runes := []rune(value)
	out := make([]rune, 0, len(runes))
	last := runes[0]
	count := 1
	out = append(out, last)
	for i := 1; i < len(runes); i++ {
		if runes[i] == last {
			count++
			if count <= 2 {
				out = append(out, runes[i])
			}
			continue
		}
		last = runes[i]
		count = 1
		out = append(out, runes[i])
	}
	return string(out)
}

var leetMap = map[rune]rune{
	'0': 'o',
	'1': 'i',
	'2': 'z',
	'3': 'e',
	'4': 'a',
	'5': 's',
	'6': 'g',
	'7': 't',
	'8': 'b',
	'9': 'g',
	'@': 'a',
	'$': 's',
	'!': 'i',
}

var latinToCyrillicConfusable = map[rune]rune{
	'a': 'а',
	'b': 'в',
	'c': 'с',
	'e': 'е',
	'h': 'н',
	'k': 'к',
	'm': 'м',
	'o': 'о',
	'p': 'р',
	't': 'т',
	'x': 'х',
	'y': 'у',
}

func simHash(value string) uint64 {
	grams := trigrams(value)
	if len(grams) == 0 {
		return 0
	}
	var acc [64]int
	for _, gram := range grams {
		h := fnvHash64(gram)
		for i := 0; i < 64; i++ {
			if (h>>uint(i))&1 == 1 {
				acc[i]++
			} else {
				acc[i]--
			}
		}
	}
	var out uint64
	for i := 0; i < 64; i++ {
		if acc[i] > 0 {
			out |= 1 << uint(i)
		}
	}
	return out
}

func simHashSimilarity(a uint64, b uint64) float64 {
	if a == 0 && b == 0 {
		return 0
	}
	diff := bits.OnesCount64(a ^ b)
	return 1.0 - float64(diff)/64.0
}

func fnvHash64(value string) uint64 {
	h := fnv.New64a()
	_, _ = h.Write([]byte(value))
	return h.Sum64()
}

func trigrams(value string) []string {
	runes := []rune(value)
	if len(runes) == 0 {
		return nil
	}
	if len(runes) < 3 {
		return []string{value}
	}
	grams := make([]string, 0, len(runes)-2)
	for i := 0; i <= len(runes)-3; i++ {
		grams = append(grams, string(runes[i:i+3]))
	}
	return grams
}

func containsStem(word string, stem string) bool {
	if stem == "" {
		return false
	}
	if word == stem {
		return true
	}
	if len(word) < len(stem) {
		return false
	}
	return strings.Contains(word, stem)
}

func maxAllowedDeviation(maxLen int) int {
	if maxLen <= 5 {
		return 1
	}
	return 2
}

func absInt(value int) int {
	if value < 0 {
		return -value
	}
	return value
}

func levenshteinDistanceLimited(a []rune, b []rune, maxDistance int) int {
	if maxDistance < 0 {
		maxDistance = 0
	}
	if len(a) == 0 {
		if len(b) > maxDistance {
			return maxDistance + 1
		}
		return len(b)
	}
	if len(b) == 0 {
		if len(a) > maxDistance {
			return maxDistance + 1
		}
		return len(a)
	}
	if absInt(len(a)-len(b)) > maxDistance {
		return maxDistance + 1
	}

	prev := make([]int, len(b)+1)
	curr := make([]int, len(b)+1)
	for j := 0; j <= len(b); j++ {
		prev[j] = j
	}

	for i := 1; i <= len(a); i++ {
		curr[0] = i
		rowMin := curr[0]
		for j := 1; j <= len(b); j++ {
			cost := 0
			if a[i-1] != b[j-1] {
				cost = 1
			}
			del := prev[j] + 1
			ins := curr[j-1] + 1
			sub := prev[j-1] + cost

			best := del
			if ins < best {
				best = ins
			}
			if sub < best {
				best = sub
			}
			curr[j] = best
			if best < rowMin {
				rowMin = best
			}
		}
		if rowMin > maxDistance {
			return maxDistance + 1
		}
		prev, curr = curr, prev
	}
	if prev[len(b)] > maxDistance {
		return maxDistance + 1
	}
	return prev[len(b)]
}
