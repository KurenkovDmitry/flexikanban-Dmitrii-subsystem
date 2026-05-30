package app

import "moderation-service/internal/domain"

var builtinHardTerms = []string{
	"fuck",
	"fucking",
	"shit",
	"bitch",
	"cunt",
	"asshole",
	"motherfucker",
	"bastard",
	"dick",
	"pussy",
	"slut",
	"whore",
	"хуй",
	"хуе",
	"пизд",
	"бляд",
	"сука",
	"еб",
	"ёб",
	"мудак",
	"гандон",
	"пидор",
	"залуп",
}

var builtinSoftTerms = []string{
	"damn",
	"crap",
	"hell",
	"jerk",
	"suck",
	"черт",
	"дурак",
	"идиот",
	"тупой",
	"ублюдок",
}

var hardStemSeeds = []string{
	"fuck",
	"shit",
	"cunt",
	"bitch",
	"asshole",
	"dick",
	"pussy",
	"slut",
	"whore",
	"хуй",
	"пизд",
	"бляд",
	"еб",
	"сука",
	"мудак",
	"гандон",
	"пидор",
	"залуп",
}

var softStemSeeds = []string{
	"damn",
	"crap",
	"hell",
	"suck",
	"jerk",
	"черт",
	"дурак",
	"идиот",
	"туп",
	"ублюд",
}

var allowTerms = []string{
	"assistant",
	"class",
	"classic",
	"pass",
	"passion",
	"assessment",
	"grass",
	"bass",
}

var pronouns = map[string]struct{}{
	"you":  {},
	"your": {},
	"u":    {},
	"ya":   {},
	"ты":   {},
	"тебя": {},
	"тебе": {},
	"вы":   {},
	"вас":  {},
	"вам":  {},
	"твой": {},
	"ваш":  {},
}

var negativeHints = map[string]struct{}{
	"hate":     {},
	"awful":    {},
	"stupid":   {},
	"idiot":    {},
	"moron":    {},
	"loser":    {},
	"bad":      {},
	"worse":    {},
	"worst":    {},
	"ненавижу": {},
	"ужас":     {},
	"плохо":    {},
	"хуже":     {},
	"тупой":    {},
	"идиот":    {},
	"дебил":    {},
}

var intensifiers = map[string]struct{}{
	"very":    {},
	"so":      {},
	"really":  {},
	"totally": {},
	"super":   {},
	"крайне":  {},
	"очень":   {},
	"совсем":  {},
}

var insultTerms = map[string]struct{}{
	"idiot":  {},
	"moron":  {},
	"loser":  {},
	"jerk":   {},
	"stupid": {},
	"козел":  {},
	"идиот":  {},
	"дурак":  {},
	"тупой":  {},
	"тупица": {},
	"дебил":  {},
	"мразь":  {},
}

var hardStems = normalizeList(hardStemSeeds)
var softStems = normalizeList(softStemSeeds)

func normalizeList(items []string) []string {
	out := make([]string, 0, len(items))
	for _, item := range items {
		norm := normalizeWord(item)
		if norm != "" {
			out = append(out, norm)
		}
	}
	return out
}

func toLexiconTerms(source string, severity domain.Severity, values []string) []domain.LexiconTerm {
	terms := make([]domain.LexiconTerm, 0, len(values))
	for _, value := range values {
		terms = append(terms, domain.LexiconTerm{Term: value, Normalized: normalizeWord(value), Severity: severity, Source: source})
	}
	return terms
}
