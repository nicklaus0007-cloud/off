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
        if seen * 5 >= count * 4 { return value.max(60) as f32; }
    }
    255.0
}

/// Position of a value between two levels, from 0 to 1.
fn ramp(v: f32, from: f32, to: f32) -> f32 { ((v-from)/(to-from)).clamp(0.0, 1.0) }

fn channels(pixel: i32) -> [f32; 3] {
    let v = pixel as u32;
    [((v >> 16) & 255) as f32, ((v >> 8) & 255) as f32, (v & 255) as f32]
}

/// Paper brightness everywhere, interpolated from a coarse grid.
struct Lighting { levels: Vec<f32>, cols: usize, step: usize }
impl Lighting {
    fn new(pixels: &[i32], width: usize, height: usize) -> Self {
        let step = (width.min(height) / 24).clamp(8, 80);
        let (cols, rows) = ((width-1)/step + 2, (height-1)/step + 2);
        let mut levels = Vec::with_capacity(cols * rows);
        for row in 0..rows {
            for col in 0..cols {
                levels.push(paper(pixels, width, height, (col * step).min(width - 1),
                                  (row * step).min(height - 1), step));
            }
        }
        Self { levels, cols, step }
    }
    fn row(&self, y: usize, line: &mut [f32]) {
        let v = (y % self.step) as f32 / self.step as f32;
        let top = (y / self.step) * self.cols;
        let blend: Vec<f32> = (0..self.cols)
            .map(|c| self.levels[top+c]*(1.0-v) + self.levels[top+self.cols+c]*v).collect();
        for (x, white) in line.iter_mut().enumerate() {
            let (col, u) = (x / self.step, (x % self.step) as f32 / self.step as f32);
            *white = blend[col]*(1.0-u) + blend[col+1]*u;
        }
    }
}

/// Colour cast of the paper under the lamp, as a gain per channel.
fn cast(pixels: &[i32], width: usize, height: usize, lighting: &Lighting) -> [f32; 3] {
    let (mut sum, mut total) = ([0f32; 3], 0f32);
    let mut white = vec![0.0; width];
    for y in (0..height).step_by(5) {
        lighting.row(y, &mut white);
        for x in (0..width).step_by(5) {
            let pixel = pixels[y*width + x];
            let l = light(pixel) as f32;
            if !(0.94..1.08).contains(&(l / white[x])) { continue; }
            for (s, c) in sum.iter_mut().zip(channels(pixel)) { *s += c; }
            total += l;
        }
    }
    if total == 0.0 { return [1.0; 3]; }
    sum.map(|s| (s / total).clamp(0.75, 1.3))
}

/// Filters, numbered as in Scan.java: 2 magic, 3 black and white, 4 brighten, 5 enhance,
/// 6 no shadow, 7 ink saving, 8 invert, 9 no watermark, 10 no coloured pen.
pub fn clean(pixels: &mut [i32], width: usize, height: usize, mode: i32) -> bool {
    if width == 0 || height == 0 || width > 2600 || height > 2600 || pixels.len() != width * height
        || !(2..=10).contains(&mode) {
        return false;
    }
    let lighting = Lighting::new(pixels, width, height);
    let mut white = vec![0f32; width];
    let tint = if matches!(mode, 5 | 6 | 9 | 10) { cast(pixels, width, height, &lighting) } else { [1.0; 3] };
    let luma: Vec<u8> = if matches!(mode, 5 | 7..=10) {
        pixels.iter().map(|&p| light(p) as u8).collect()
    } else { Vec::new() };
    // Coloured ink, on a 0 to 255 scale
    let ink: Vec<u8> = if mode == 10 {
        let mut ink = Vec::with_capacity(pixels.len());
        for (y, line) in pixels.chunks_exact(width).enumerate() {
            lighting.row(y, &mut white);
            for (&pixel, &w) in line.iter().zip(&white) {
                let c = channels(pixel);
                let n = [c[0]/tint[0], c[1]/tint[1], c[2]/tint[2]];
                let gap = n[0].max(n[1]).max(n[2]) - n[0].min(n[1]).min(n[2]);
                ink.push((gap / w * 255.0).min(255.0) as u8);
            }
        }
        ink
    } else { Vec::new() };
    for (y, line) in pixels.chunks_exact_mut(width).enumerate() {
        lighting.row(y, &mut white);
        let rows = [y.saturating_sub(1)*width, y*width, (y+1).min(height-1)*width];
        for (x, pixel) in line.iter_mut().enumerate() {
            let w = white[x];
            let cols = [x.saturating_sub(1), x, (x+1).min(width-1)];
            // Local detail, to sharpen strokes
            let detail = if luma.is_empty() { 0.0 } else {
                let mut sum = 0u32;
                for r in rows { for c in cols { sum += luma[r+c] as u32; } }
                0.9 * (luma[y*width+x] as f32 - sum as f32/9.0) / w
            };
            let c = channels(*pixel);
            let flat = |i: usize| c[i] / w / tint[i];
            let gray = light(*pixel) as f32 / w + detail;
            let strong = |i: usize| ramp(flat(i) + detail, 0.22, 0.88);
            let rgb: [f32; 3] = match mode {
                2 => c.map(|v| v*268.0/w - 12.0),
                3 => [if (light(*pixel) as f32) < w*0.84 { 0.0 } else { 255.0 }; 3],
                4 => c.map(|v| v * (1.0 + (250.0/w - 1.0)*0.7)),
                5 => [0, 1, 2].map(|i| strong(i)*255.0),
                6 => [0, 1, 2].map(|i| flat(i)*243.0),
                7 => [255.0 - (1.0 - ramp(gray, 0.22, 0.88))*128.0; 3],
                8 => [255.0 - ramp(gray, 0.22, 0.88)*255.0; 3],
                9 => [0, 1, 2].map(|i| ramp(flat(i) + detail, 0.15, 0.7)*255.0),
                _ => {
                    // The halo of a stroke is paler than its centre: look around
                    let mut near = 0;
                    for r in rows { for c in cols { near = near.max(ink[r+c]); } }
                    let gone = ramp(near as f32 / 255.0, 0.10, 0.18);
                    [0, 1, 2].map(|i| (strong(i)*(1.0-gone) + gone)*255.0)
                }
            };
            let byte = |v: f32| v.clamp(0.0, 255.0) as u32;
            *pixel = (0xff000000 | byte(rgb[0]) << 16 | byte(rgb[1]) << 8 | byte(rgb[2])) as i32;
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
        assert!(clean(&mut pixels,256,128,2));
        assert!(light(pixels[32]) > 245 && light(pixels[218]) > 245);
        assert!(light(pixels[1280+32]) < 40);
    }
    #[test]
    fn binary_on_two_paper_levels() {
        for level in [138,239] {
            let mut pixels = vec![gray(level);63*67];
            pixels[150] = gray(level-50);
            assert!(clean(&mut pixels,63,67,3));
            assert_eq!(pixels[150],gray(0));
            assert_eq!(pixels[151],gray(255));
        }
    }
    #[test]
    fn blue_stamp_stays_blue() {
        let mut pixels = vec![gray(185);65*65];
        pixels[231] = 0xff173199u32 as i32;
        assert!(clean(&mut pixels,65,65,2));
        assert!((pixels[231]&255) > 180 && ((pixels[231]>>16)&255) < 40);
    }
    #[test]
    fn input_limits() {
        assert!(!clean(&mut [],0,4,3));
        assert!(!clean(&mut [0],2601,1,3));
        assert!(!clean(&mut [0],3,3,2));
        assert!(clean(&mut [-1],1,1,2));
    }
    /// Warm lamp, shadow from left to right, one black stroke, one blue stroke, one pale mark.
    fn sheet() -> Vec<i32> {
        (0..200*200).map(|i| {
            let (x, y) = (i%200, i/200);
            let shade = 1.0 - 0.3 * x as f32 / 200.0;
            let c = if (40..44).contains(&y) { [30.0, 30.0, 30.0] }
                else if (90..94).contains(&y) { [40.0, 60.0, 190.0] }
                else if (140..144).contains(&y) { [172.0, 166.0, 156.0] }
                else { [215.0, 208.0, 195.0] };
            let [r, g, b] = c.map(|v| (v*shade) as u32);
            (0xff000000 | r << 16 | g << 8 | b) as i32
        }).collect()
    }
    fn at(mode: i32, y: usize) -> [f32; 3] {
        let mut pixels = sheet();
        assert!(clean(&mut pixels, 200, 200, mode));
        channels(pixels[y*200 + 100])
    }
    #[test]
    fn every_filter_does_its_job() {
        for mode in [2, 3, 5, 7, 9, 10] {
            assert!(at(mode, 15).iter().all(|&v| v > 225.0), "papier, filtre {mode} : {:?}", at(mode, 15));
        }
        for mode in [2, 3, 4, 5, 6, 9, 10] { assert!(at(mode, 42)[0] < 60.0, "texte, filtre {mode}"); }
        assert!(at(4, 15)[0] > 200.0 && at(6, 15)[0] > 225.0);
        assert!((100.0..150.0).contains(&at(7, 42)[0]));
        assert!(at(8, 15)[0] < 20.0 && at(8, 42)[0] > 235.0);
        assert!(at(9, 142)[0] > 250.0 && at(5, 142)[0] < 240.0);
        let blue = at(5, 92);
        assert!(blue[2] > blue[0] + 100.0);
        assert!(at(10, 92).iter().all(|&v| v > 245.0));
    }
    #[test]
    fn shadow_is_removed() {
        let mut pixels = sheet();
        assert!(clean(&mut pixels, 200, 200, 6));
        let (a, b) = (channels(pixels[15*200+10]), channels(pixels[15*200+190]));
        assert!((a[0]-b[0]).abs() < 14.0 && (a[0]-a[2]).abs() < 14.0, "{a:?} {b:?}");
    }
    #[test]
    fn unknown_filter() {
        assert!(!clean(&mut [-1], 1, 1, 1));
        assert!(!clean(&mut [-1], 1, 1, 11));
    }
}
