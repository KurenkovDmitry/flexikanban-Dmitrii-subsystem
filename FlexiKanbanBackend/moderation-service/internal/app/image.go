package app

import (
	"image"
	"image/color"
	_ "image/gif"
	_ "image/jpeg"
	_ "image/png"
	"io"
)

func ComputeDHash(reader io.Reader) (uint64, error) {
	img, _, err := image.Decode(reader)
	if err != nil {
		return 0, err
	}
	sanitized, err := sanitizeForModeration(img)
	if err != nil {
		return 0, err
	}
	return computeDHashFromImage(sanitized)
}

func ComputeLegacyDHash(reader io.Reader) (uint64, error) {
	img, _, err := image.Decode(reader)
	if err != nil {
		return 0, err
	}
	return computeDHashFromImage(img)
}

func sanitizeForModeration(img image.Image) (*image.Gray, error) {
	bounds := img.Bounds()
	width := bounds.Dx()
	height := bounds.Dy()
	if width == 0 || height == 0 {
		return nil, errInvalidImage
	}

	const (
		targetW = 48
		targetH = 48
	)

	gray := image.NewGray(image.Rect(0, 0, targetW, targetH))
	for y := 0; y < targetH; y++ {
		sy := bounds.Min.Y + (y*height)/targetH
		if sy >= bounds.Max.Y {
			sy = bounds.Max.Y - 1
		}
		for x := 0; x < targetW; x++ {
			sx := bounds.Min.X + (x*width)/targetW
			if sx >= bounds.Max.X {
				sx = bounds.Max.X - 1
			}
			gray.SetGray(x, y, color.GrayModel.Convert(img.At(sx, sy)).(color.Gray))
		}
	}

	pixelateGray(gray, 4)
	quantizeGray(gray, 16)
	blurGray(gray)
	return gray, nil
}

func pixelateGray(img *image.Gray, block int) {
	if img == nil || block <= 1 {
		return
	}
	bounds := img.Bounds()
	width := bounds.Dx()
	height := bounds.Dy()

	for by := 0; by < height; by += block {
		for bx := 0; bx < width; bx += block {
			sum := 0
			count := 0
			maxY := minInt(by+block, height)
			maxX := minInt(bx+block, width)
			for y := by; y < maxY; y++ {
				for x := bx; x < maxX; x++ {
					sum += int(img.GrayAt(x, y).Y)
					count++
				}
			}
			if count == 0 {
				continue
			}
			avg := uint8(sum / count)
			for y := by; y < maxY; y++ {
				for x := bx; x < maxX; x++ {
					img.SetGray(x, y, color.Gray{Y: avg})
				}
			}
		}
	}
}

func quantizeGray(img *image.Gray, levels int) {
	if img == nil || levels < 2 {
		return
	}
	step := 256 / levels
	if step < 1 {
		step = 1
	}
	for i := range img.Pix {
		value := int(img.Pix[i])
		bucket := value / step
		quantized := bucket*step + step/2
		if quantized > 255 {
			quantized = 255
		}
		img.Pix[i] = uint8(quantized)
	}
}

func blurGray(img *image.Gray) {
	if img == nil {
		return
	}
	bounds := img.Bounds()
	width := bounds.Dx()
	height := bounds.Dy()
	if width == 0 || height == 0 {
		return
	}

	out := make([]uint8, len(img.Pix))
	for y := 0; y < height; y++ {
		for x := 0; x < width; x++ {
			sum := 0
			count := 0
			for ny := maxInt(0, y-1); ny <= minInt(height-1, y+1); ny++ {
				for nx := maxInt(0, x-1); nx <= minInt(width-1, x+1); nx++ {
					sum += int(img.GrayAt(nx, ny).Y)
					count++
				}
			}
			out[img.PixOffset(x, y)] = uint8(sum / count)
		}
	}
	copy(img.Pix, out)
}

func computeDHashFromImage(img image.Image) (uint64, error) {
	bounds := img.Bounds()
	width := bounds.Dx()
	height := bounds.Dy()
	if width == 0 || height == 0 {
		return 0, errInvalidImage
	}

	gridW := 9
	gridH := 8
	pixels := make([]uint8, 0, gridW*gridH)
	for y := 0; y < gridH; y++ {
		sy := bounds.Min.Y + int(float64(y)*float64(height)/float64(gridH))
		for x := 0; x < gridW; x++ {
			sx := bounds.Min.X + int(float64(x)*float64(width)/float64(gridW))
			c := color.GrayModel.Convert(img.At(sx, sy)).(color.Gray)
			pixels = append(pixels, c.Y)
		}
	}

	var hash uint64
	bit := 63
	for y := 0; y < gridH; y++ {
		row := pixels[y*gridW : (y+1)*gridW]
		for x := 0; x < gridW-1; x++ {
			if row[x] > row[x+1] {
				hash |= 1 << uint(bit)
			}
			bit--
		}
	}
	return hash, nil
}

func minInt(a int, b int) int {
	if a < b {
		return a
	}
	return b
}

func maxInt(a int, b int) int {
	if a > b {
		return a
	}
	return b
}

type imageDecodeError struct{}

func (e imageDecodeError) Error() string {
	return "invalid image"
}

var errInvalidImage = imageDecodeError{}
