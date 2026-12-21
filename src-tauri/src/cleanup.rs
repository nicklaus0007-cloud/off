//! Offline document filters. The input is an opaque Android ARGB bitmap.
fn light(pixel: i32) -> usize {
    let v = pixel as u32;
    ((77 * ((v >> 16) & 255) + 150 * ((v >> 8) & 255) + 29 * (v & 255)) >> 8) as usize
}

// Sample a high percentile rather than the maximum so a glare spot can't
// determine the paper brightness for an entire patch.
fn paper(pixels: &[i32], width: usize, height: usize, x: usize, y: usize, radius: usize) -> f32 {
    let mut hist = [0usize; 256];
    let mut count = 0;
    for row in (y.saturating_sub(radius)..(y + radius + 1).min(height)).step_by(2) {
        for col in (x.saturating_sub(radius)..(x + radius + 1).min(width)).step_by(2) {
            hist[light(pixels[row * width + col])] += 1;
            count += 1;
        }
    }
    let mut seen = 0;
    for (value, n) in hist.iter().enumerate() {
        seen += *n;
        if seen * 5 >= count * 4 { return value.max(85) as f32; }
    }
    255.0
}

pub fn clean(pixels: &mut [i32], width: usize, height: usize, binary: bool) -> bool {
    if width == 0 || height == 0 || width > 2600 || height > 2600 || pixels.len() != width * height {
        return false;
    }
    let step = (width.min(height) / 24).clamp(8, 80);
    let cols = (width - 1) / step + 2;
    let rows = (height - 1) / step + 2;
    let mut levels = Vec::with_capacity(cols * rows);
    for row in 0..rows {
        for col in 0..cols {
            levels.push(paper(pixels, width, height, (col * step).min(width - 1),
                              (row * step).min(height - 1), step));
        }
    }
    // Column weights don't depend on the row, and each row only needs one blended
    // line of the grid: no division left in the per-pixel loop.
    let weights: Vec<(usize, f32)> =
        (0..width).map(|x| (x / step, (x % step) as f32 / step as f32)).collect();
    let mut blend = vec![0f32; cols];
    for (y, line) in pixels.chunks_exact_mut(width).enumerate() {
        let v = (y % step) as f32 / step as f32;
        let top = (y / step) * cols;
        for (col, level) in blend.iter_mut().enumerate() {
            *level = levels[top + col] * (1.0-v) + levels[top + cols + col] * v;
        }
        for (pixel, &(col, u)) in line.iter_mut().zip(&weights) {
            let white = blend[col] * (1.0-u) + blend[col+1] * u;
            if binary {
                *pixel = if (light(*pixel) as f32) < white * 0.84 { 0xff000000u32 as i32 } else { -1 };
            } else {
                let rgb = *pixel as u32;
                let gain = 268.0 / white;
                let channel = |shift: u32| -> u32 {
                    ((((rgb >> shift) & 255) as f32 * gain - 12.0).clamp(0.0, 255.0)) as u32
                };
                *pixel = (0xff000000 | channel(16) << 16 | channel(8) << 8 | channel(0)) as i32;
            }
        }
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;
    fn gray(v: i32) -> i32 { (0xff000000u32 as i32) | v * 0x010101 }
    #[test]
    fn smooth_shadow_keeps_dark_letters() {
        let mut pixels: Vec<_> = (0..256*128).map(|i| gray(124+(i%256)/2)).collect();
        pixels[1280+32] = gray(22);
        assert!(clean(&mut pixels,256,128,false));
        assert!(light(pixels[32]) > 245 && light(pixels[218]) > 245);
        assert!(light(pixels[1280+32]) < 40);
    }
    #[test]
    fn binary_on_two_paper_levels() {
        for level in [138,239] {
            let mut pixels = vec![gray(level);63*67];
            pixels[150] = gray(level-50);
            assert!(clean(&mut pixels,63,67,true));
            assert_eq!(pixels[150],gray(0));
            assert_eq!(pixels[151],gray(255));
        }
    }
    #[test]
    fn blue_stamp_stays_blue() {
        let mut pixels = vec![gray(185);65*65];
        pixels[231] = 0xff173199u32 as i32;
        assert!(clean(&mut pixels,65,65,false));
        assert!((pixels[231]&255) > 180 && ((pixels[231]>>16)&255) < 40);
    }
    #[test]
    fn input_limits() {
        assert!(!clean(&mut [],0,4,true));
        assert!(!clean(&mut [0],2601,1,true));
        assert!(!clean(&mut [0],3,3,false));
        assert!(clean(&mut [-1],1,1,false));
    }
}
