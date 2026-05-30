package app

import (
	"bytes"
	"image"
	"image/color"
	"image/png"
	"math/bits"
	"testing"
)

func TestFileModeration_ComputeDHashRejectsInvalidImage(t *testing.T) {
	t.Parallel()

	if _, err := ComputeDHash(bytes.NewReader([]byte("not-an-image"))); err == nil {
		t.Fatalf("input=%q expected.error!=nil actual.error=nil", "not-an-image")
	}
}

func TestFileModeration_ComputeDHashRemainsStableForNoisyVariant(t *testing.T) {
	t.Parallel()

	base := encodePNG(t, buildTestImage(false))
	variant := encodePNG(t, buildTestImage(true))

	baseHash, err := ComputeDHash(bytes.NewReader(base))
	if err != nil {
		t.Fatalf("ComputeDHash(base) error: %v", err)
	}
	variantHash, err := ComputeDHash(bytes.NewReader(variant))
	if err != nil {
		t.Fatalf("ComputeDHash(variant) error: %v", err)
	}

	distance := bits.OnesCount64(baseHash ^ variantHash)
	if distance > 20 {
		t.Fatalf(
			"input=synthetic_images expected.distance<=20 actual.distance=%d expected.base_hash=%016x actual.variant_hash=%016x",
			distance,
			baseHash,
			variantHash,
		)
	}
}

func buildTestImage(addNoise bool) image.Image {
	const size = 192
	img := image.NewRGBA(image.Rect(0, 0, size, size))

	for y := 0; y < size; y++ {
		for x := 0; x < size; x++ {
			gray := uint8((x + y) % 256)
			img.Set(x, y, color.RGBA{R: gray, G: gray, B: gray, A: 255})
		}
	}

	for y := 48; y < 144; y++ {
		for x := 52; x < 140; x++ {
			img.Set(x, y, color.RGBA{R: 220, G: 40, B: 40, A: 255})
		}
	}

	if addNoise {
		for x := 0; x < size; x += 2 {
			y := (x*37 + 11) % size
			img.Set(x, y, color.RGBA{R: 15, G: 240, B: 140, A: 255})
		}
	}

	return img
}

func encodePNG(t *testing.T, img image.Image) []byte {
	t.Helper()
	var buf bytes.Buffer
	if err := png.Encode(&buf, img); err != nil {
		t.Fatalf("png.Encode error: %v", err)
	}
	return buf.Bytes()
}
