//! Locate a sheet from its four straight borders in a reduced luminance image.
//!
//! Text is wiped first, straight borders are collected with a Hough transform, then every
//! plausible quadrilateral is scored on how well its sides separate the sheet from the
//! background. Brightness alone is never trusted: a glare on a pale table is as light as paper.
type Point = [f32; 2];
/// cos, sin, distance to the origin, and whether it is the edge of the picture.
type Line = (f32, f32, f32, bool);

const ANGLES: i32 = 180;
/// Smallest brightness step between the sheet and its surroundings.
const STEP: f32 = 6.0;
/// Support granted to a side that lies outside the picture.
const OUTSIDE: f32 = 0.45;

struct Plane { data: Vec<f32>, w: usize, h: usize }
impl Plane {
    fn at(&self, x: f32, y: f32) -> f32 {
        let x = x.clamp(0.0, self.w as f32 - 1.001);
        let y = y.clamp(0.0, self.h as f32 - 1.001);
        let (i, j) = (x as usize, y as usize);
        let (u, v) = (x - i as f32, y - j as f32);
        let k = j*self.w + i;
        let d = &self.data;
        (d[k]*(1.0-u) + d[k+1]*u)*(1.0-v) + (d[k+self.w]*(1.0-u) + d[k+self.w+1]*u)*v
    }
    fn inside(&self, x: f32, y: f32) -> bool {
        x >= 0.0 && y >= 0.0 && x <= self.w as f32 - 1.0 && y <= self.h as f32 - 1.0
    }
}

/// Maximum (or minimum) over a square window.
fn spread(src: &[u8], w: usize, h: usize, r: usize, max: bool) -> Vec<u8> {
    let pick = |a: u8, b: u8| if max { a.max(b) } else { a.min(b) };
    let mut rows = vec![0; w*h];
    for y in 0..h {
        let line = &src[y*w..(y+1)*w];
        for x in 0..w {
            rows[y*w+x] = line[x.saturating_sub(r)..(x+r+1).min(w)].iter().copied().fold(line[x], pick);
        }
    }
    let mut out = rows.clone();
    for y in 0..h {
        for k in y.saturating_sub(r)..(y+r+1).min(h) {
            for x in 0..w { out[y*w+x] = pick(out[y*w+x], rows[k*w+x]); }
        }
    }
    out
}

fn smooth(src: &[f32], w: usize, h: usize) -> Vec<f32> {
    let mut out = vec![0.0; w*h];
    for y in 0..h {
        let (up, down) = (y.saturating_sub(1)*w, (y+1).min(h-1)*w);
        for x in 0..w {
            let (l, r) = (x.saturating_sub(1), (x+1).min(w-1));
            let row = |k: usize| src[k+l] + 2.0*src[k+x] + src[k+r];
            out[y*w+x] = (row(up) + 2.0*row(y*w) + row(down)) / 16.0;
        }
    }
    out
}

fn cross(a: &Line, b: &Line) -> Option<Point> {
    let d = a.0*b.1 - a.1*b.0;
    if d.abs() < 1e-3 { return None; }
    Some([(a.2*b.1 - a.1*b.2)/d, (a.0*b.2 - a.2*b.0)/d])
}

/// Straight borders with the most support, plus the four edges of the picture.
fn lines(s: &Plane) -> Vec<Line> {
    let (w, h) = (s.w, s.h);
    let mut gx = vec![0f32; w*h];
    let mut gy = vec![0f32; w*h];
    let mut force = vec![0f32; w*h];
    for y in 1..h-1 {
        for x in 1..w-1 {
            let i = y*w + x;
            gx[i] = (s.data[i+1] - s.data[i-1]) / 2.0;
            gy[i] = (s.data[i+w] - s.data[i-w]) / 2.0;
            force[i] = gx[i].hypot(gy[i]);
        }
    }
    let shift = (w as f32).hypot(h as f32).ceil() as i32;
    let range = 2*shift + 1;
    let trig: Vec<(f32, f32)> = (0..ANGLES)
        .map(|t| (t as f32 * std::f32::consts::PI / ANGLES as f32).sin_cos())
        .map(|(sin, cos)| (cos, sin)).collect();
    let mut votes = vec![0f32; (ANGLES*range) as usize];
    for y in 2..h-2 {
        for x in 2..w-2 {
            let i = y*w + x;
            let m = force[i];
            if m < 1.2 { continue; }
            // Keep only the crest of each border
            let next = (gy[i]/m).round() as isize * w as isize + (gx[i]/m).round() as isize;
            if force[(i as isize + next) as usize] > m || force[(i as isize - next) as usize] > m { continue; }
            let angle = (gy[i].atan2(gx[i]) * ANGLES as f32 / std::f32::consts::PI).round() as i32;
            for k in -4..=4 {
                let t = (angle + k).rem_euclid(ANGLES);
                let (cos, sin) = trig[t as usize];
                let d = (x as f32*cos + y as f32*sin).round() as i32 + shift;
                votes[(t*range + d) as usize] += m.min(6.0);
            }
        }
    }
    let mut found = Vec::new();
    while found.len() < 26 {
        let (mut best, mut at) = (0.0, 0);
        for (i, &v) in votes.iter().enumerate() { if v > best { best = v; at = i as i32; } }
        if best < w.min(h) as f32 * 0.25 { break; }
        let (t, d) = (at/range, at%range - shift);
        found.push((trig[t as usize].0, trig[t as usize].1, d as f32, false));
        for k in -5..=5 {
            // Past 0 or 180 degrees the same line has the opposite distance
            let sign = if (0..ANGLES).contains(&(t+k)) { 1 } else { -1 };
            for q in -4..=4 {
                let z = sign*d + q + shift;
                if (0..range).contains(&z) { votes[((t+k).rem_euclid(ANGLES)*range + z) as usize] = 0.0; }
            }
        }
    }
    found.extend([(1.0, 0.0, 0.0, true), (1.0, 0.0, w as f32 - 1.0, true),
                  (0.0, 1.0, 0.0, true), (0.0, 1.0, h as f32 - 1.0, true)]);
    found
}

/// Unit normal of the side p-q pointing towards the centre, and the side length.
fn inward(p: Point, q: Point, centre: Point) -> (f32, f32, f32) {
    let length = (q[0]-p[0]).hypot(q[1]-p[1]).max(1e-3);
    let (x, y) = (-(q[1]-p[1])/length, (q[0]-p[0])/length);
    if x*(centre[0]-p[0]) + y*(centre[1]-p[1]) < 0.0 { (-x, -y, length) } else { (x, y, length) }
}

/// Share of the side with a lighter inside, share with a darker inside, and how much the
/// border carries on past its corners (a table edge does, a sheet does not).
fn side(s: &Plane, p: Point, q: Point, centre: Point) -> ([f32; 2], f32) {
    let (nx, ny, length) = inward(p, q, centre);
    let step = |x: f32, y: f32| if s.inside(x, y) {
        s.at(x+3.0*nx, y+3.0*ny) - s.at(x-3.0*nx, y-3.0*ny)
    } else { 0.0 };
    let n = (length/6.0).round().clamp(8.0, 40.0) as usize;
    let mut share = [0.0; 2];
    for i in 0..n {
        let t = (i as f32 + 0.5) / n as f32;
        let d = step(p[0]+(q[0]-p[0])*t, p[1]+(q[1]-p[1])*t);
        if d > STEP { share[0] += 1.0; } else if d < -STEP { share[1] += 1.0; }
    }
    let (dx, dy) = ((q[0]-p[0])/length, (q[1]-p[1])/length);
    let mut past = 0.0;
    for i in 1..=4 {
        let e = 4.0 + i as f32 * s.w.max(s.h) as f32 * 0.018;
        for (x, y) in [(p[0]-dx*e, p[1]-dy*e), (q[0]+dx*e, q[1]+dy*e)] {
            if step(x, y).abs() > STEP { past += 0.125; }
        }
    }
    (share.map(|v| v / n as f32), past)
}

/// Slide a side onto the strongest contrast nearby, ignoring stray points.
fn adjust(s: &Plane, p: Point, q: Point, centre: Point, dark: bool) -> Line {
    let (nx, ny, _) = inward(p, q, centre);
    let sign = if dark { -1.0 } else { 1.0 };
    let mut points = Vec::with_capacity(60);
    for i in 0..60 {
        let t = 0.03 + 0.94 * i as f32 / 59.0;
        let (x, y) = (p[0]+(q[0]-p[0])*t, p[1]+(q[1]-p[1])*t);
        let mut best = (1.0, None);
        for k in -10..=10 {
            let o = k as f32 * 0.5;
            let v = sign * (s.at(x+(o+1.0)*nx, y+(o+1.0)*ny) - s.at(x+(o-1.0)*nx, y+(o-1.0)*ny));
            if v > best.0 { best = (v, Some(o)); }
        }
        if let Some(o) = best.1 { points.push((t, o)); }
    }
    let (mut a, mut b) = (0.0, 0.0);
    for limit in [2.5, 1.5, 1.0, 1.0] {
        if points.len() < 8 { break; }
        let n = points.len() as f32;
        let (mut st, mut so, mut stt, mut sto) = (0.0, 0.0, 0.0, 0.0);
        for &(t, o) in &points { st += t; so += o; stt += t*t; sto += t*o; }
        let det: f32 = n*stt - st*st;
        if det < 1e-4 { break; }
        b = (n*sto - st*so) / det;
        a = (so - b*st) / n;
        let near: Vec<(f32, f32)> = points.iter().copied().filter(|&(t, o)| (o - a - b*t).abs() < limit).collect();
        if near.len() < 8 { break; }
        points = near;
    }
    let from = [p[0]+a*nx, p[1]+a*ny];
    let to = [q[0]+(a+b)*nx, q[1]+(a+b)*ny];
    let (x, y, _) = inward(from, to, centre);
    (x, y, x*from[0] + y*from[1], false)
}

/// Corners in pixels: top left, top right, bottom right, bottom left.
pub fn detect(gray: &[u8], w: usize, h: usize) -> Option<[f32; 8]> {
    if !(32..=512).contains(&w) || !(32..=512).contains(&h) || gray.len() != w*h { return None; }
    let big = w.max(h) as f32;
    // Closing: wipes dark text and thin rules, keeps the sheet
    let r = ((big/110.0).round() as usize).max(2);
    let closed = spread(&spread(gray, w, h, r, true), w, h, r, false);
    let closed: Vec<f32> = closed.into_iter().map(f32::from).collect();
    let s = Plane { data: smooth(&smooth(&closed, w, h), w, h), w, h };
    let lines = lines(&s);

    let mut facing = Vec::new();
    for (i, a) in lines.iter().enumerate() {
        for b in &lines[i+1..] {
            if (a.0*b.0 + a.1*b.1).abs() >= 0.8 { facing.push((*a, *b)); }
        }
    }
    let (fw, fh) = (w as f32, h as f32);
    let mut best = 0.62;
    let mut kept = None;
    for (i, &(a, c)) in facing.iter().enumerate() {
        for &(b, d) in &facing[i+1..] {
            if (a.0*b.0 + a.1*b.1).abs() > 0.64 || (c.0*d.0 + c.1*d.1).abs() > 0.64 { continue; }
            if [a, b, c, d].iter().filter(|l| l.3).count() > 2 { continue; }
            let (Some(p0), Some(p1), Some(p2), Some(p3)) = (cross(&a,&b), cross(&b,&c), cross(&c,&d), cross(&d,&a)) else { continue };
            let p = [p0, p1, p2, p3];
            if p.iter().any(|v| v[0] < -fw*0.02 || v[1] < -fh*0.02 || v[0] > fw*1.02 || v[1] > fh*1.02) { continue; }
            let (mut area, mut turn) = (0.0, 0);
            for k in 0..4 {
                let (u, v, z) = (p[k], p[(k+1)%4], p[(k+2)%4]);
                area += u[0]*v[1] - v[0]*u[1];
                turn += if (v[0]-u[0])*(z[1]-v[1]) - (v[1]-u[1])*(z[0]-v[0]) > 0.0 { 1 } else { -1 };
            }
            let area = area.abs() / 2.0 / (fw*fh);
            if i32::abs(turn) != 4 || area < 0.1 { continue; }
            let size = |k: usize| (p[(k+1)%4][0]-p[k][0]).hypot(p[(k+1)%4][1]-p[k][1]);
            let l = [size(0), size(1), size(2), size(3)];
            if l[0].min(l[2]) < 0.45*l[0].max(l[2]) || l[1].min(l[3]) < 0.45*l[1].max(l[3])
                || l.iter().any(|&v| v < big*0.12) { continue; }
            let centre = [(p0[0]+p1[0]+p2[0]+p3[0])/4.0, (p0[1]+p1[1]+p2[1]+p3[1])/4.0];
            let borders = [b, c, d, a];
            let (mut sum, mut low, mut past) = ([0.0; 2], [1f32; 2], 0.0);
            for k in 0..4 {
                let (share, beyond) = if borders[k].3 { ([OUTSIDE; 2], 0.0) }
                    else { side(&s, p[k], p[(k+1)%4], centre) };
                past += beyond / 4.0;
                for m in 0..2 { sum[m] += share[m]*l[k]; low[m] = low[m].min(share[m]); }
            }
            let around: f32 = l.iter().sum();
            for m in 0..2 {
                if low[m] < 0.4 { continue; }
                let score = 0.6*sum[m]/around + 0.4*low[m] - 0.25*past + 0.18*area.sqrt()
                    - if m == 1 { 0.12 } else { 0.0 };
                if score > best { best = score; kept = Some((p, borders, centre, m == 1)); }
            }
        }
    }
    let (p, borders, centre, dark) = kept?;
    let mut fine = borders;
    for k in 0..4 {
        if !borders[k].3 { fine[k] = adjust(&s, p[k], p[(k+1)%4], centre, dark); }
    }
    let mut out = p;
    for k in 0..4 {
        if let Some(v) = cross(&fine[(k+3)%4], &fine[k]) { out[k] = v; }
        out[k] = [out[k][0].clamp(0.0, fw-1.0), out[k][1].clamp(0.0, fh-1.0)];
    }
    let area: f32 = (0..4).map(|k| out[k][0]*out[(k+1)%4][1] - out[(k+1)%4][0]*out[k][1]).sum();
    if area < 0.0 { out.reverse(); }
    let mut first = 0;
    for k in 1..4 { if out[k][0]+out[k][1] < out[first][0]+out[first][1] { first = k; } }
    let mut flat = [0.0; 8];
    for k in 0..4 { flat[2*k..2*k+2].copy_from_slice(&out[(first+k)%4]); }
    Some(flat)
}

#[cfg(test)]
mod tests {
    use super::*;
    const W: usize = 300;
    const H: usize = 400;
    /// Inside a convex quadrilateral given clockwise on screen.
    fn within(q: &[f32; 8], x: f32, y: f32) -> bool {
        (0..4).all(|k| {
            let (a, b) = (2*k, 2*((k+1)%4));
            (q[b]-q[a])*(y-q[a+1]) - (q[b+1]-q[a+1])*(x-q[a]) >= 0.0
        })
    }
    fn picture(q: &[f32; 8], paper: impl Fn(f32, f32) -> f32, table: impl Fn(f32, f32) -> f32) -> Vec<u8> {
        let mut seed = 7u32;
        (0..W*H).map(|i| {
            let (x, y) = ((i%W) as f32, (i/W) as f32);
            seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
            let noise = (seed >> 24) as f32 / 64.0 - 2.0;
            let text = (i/W)%9 < 2 && (q[0]+30.0..q[2]-40.0).contains(&x) && (q[1]+30.0..q[7]-30.0).contains(&y);
            let v = if within(q, x, y) { if text { 60.0 } else { paper(x, y) } } else { table(x, y) };
            (v + noise).clamp(0.0, 255.0) as u8
        }).collect()
    }
    fn close(found: Option<[f32; 8]>, q: &[f32; 8]) {
        let found = found.expect("feuille non trouvée");
        for i in 0..8 { assert!((found[i]-q[i]).abs() < 4.0, "{found:?} au lieu de {q:?}"); }
    }
    #[test]
    fn dark_table() {
        let q = [40.0, 45.0, 255.0, 52.0, 248.0, 360.0, 33.0, 350.0];
        close(detect(&picture(&q, |_, _| 230.0, |_, _| 60.0), W, H), &q);
    }
    /// The case that failed on a real phone: pale grey table lit from above, dark floor below.
    #[test]
    fn pale_table_with_glare_and_dark_floor() {
        let q = [36.0, 55.0, 262.0, 59.0, 255.0, 378.0, 28.0, 371.0];
        let light = |x: f32, y: f32| 1.0 - 0.25*y/H as f32 - 0.1*x/W as f32;
        let image = picture(&q, |x, y| 215.0*light(x, y),
            |x, y| if y > 386.0 { 15.0 } else { 165.0*light(x, y) + 35.0*(-((x-150.0).powi(2)+y*y)/1800.0).exp() });
        close(detect(&image, W, H), &q);
    }
    #[test]
    fn turned_sheet_on_low_contrast() {
        let q = [90.0, 50.0, 260.0, 110.0, 190.0, 340.0, 25.0, 285.0];
        close(detect(&picture(&q, |_, _| 225.0, |_, _| 203.0), W, H), &q);
    }
    #[test]
    fn dark_card_on_light_table() {
        let q = [40.0, 120.0, 260.0, 125.0, 258.0, 262.0, 38.0, 258.0];
        close(detect(&picture(&q, |_, _| 70.0, |_, _| 215.0), W, H), &q);
    }
    #[test]
    fn nothing_to_find() {
        let none = [-9.0, -9.0, -8.0, -9.0, -8.0, -8.0, -9.0, -8.0];
        assert_eq!(detect(&picture(&none, |_, _| 230.0, |x, _| 120.0 + x/5.0), W, H), None);
        assert_eq!(detect(&[238; 10000], 100, 100), None);
        assert_eq!(detect(&[0; 100], 100, 100), None);
        assert_eq!(detect(&[], usize::MAX, 0), None);
    }
}
