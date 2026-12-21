//! Locate a light sheet on a contrasting background in a reduced luminance image.
pub fn detect(gray: &[u8], w: usize, h: usize) -> Option<[i32; 8]> {
    if !(32..=512).contains(&w) || !(32..=512).contains(&h) || gray.len() != w*h {
        return None;
    }
    let mut rim = Vec::new();
    let mut histogram = [0usize; 256];
    for (i, &v) in gray.iter().enumerate() {
        let (x,y) = (i%w, i/w);
        if x < 3 || y < 3 || x >= w-3 || y >= h-3 { rim.push(v); }
        histogram[v as usize] += 1;
    }
    rim.sort_unstable();
    let bg = rim[rim.len()/2] as usize;
    let mut sum = 0;
    let paper = (0..256).find(|&v| {
        sum += histogram[v];
        sum >= gray.len()*9/10
    })?;
    if paper < bg+28 { return None; }
    let threshold = bg + (paper-bg)/2;
    let mut mask: Vec<bool> = gray.iter().map(|&v| v as usize > threshold).collect();
    let mut queue = Vec::new();
    let mut largest = 0;
    let mut result = None;
    for seed in 0..mask.len() {
        if !mask[seed] { continue; }
        queue.clear();
        queue.push(seed);
        mask[seed] = false;
        let mut n = 0;
        let mut score = [i32::MIN;4];
        let mut p = [0;8];
        while n < queue.len() {
            let i = queue[n];
            n += 1;
            let (x,y) = ((i%w) as i32, (i/w) as i32);
            for (j,s) in [-x-y,x-y,x+y,y-x].into_iter().enumerate() {
                if s > score[j] {
                    score[j] = s;
                    p[2*j] = x;
                    p[2*j+1] = y;
                }
            }
            let mut visit = |k:usize| {
                if mask[k] { mask[k] = false; queue.push(k); }
            };
            if x > 0 { visit(i-1); }
            if x+1 < w as i32 { visit(i+1); }
            if i >= w { visit(i-w); }
            if i+w < gray.len() { visit(i+w); }
        }
        if n <= largest || n < gray.len()/9 { continue; }
        let mut twice_area = 0;
        let mut convex = true;
        for i in [0,2,4,6] {
            let (j,k) = ((i+2)%8,(i+4)%8);
            twice_area += p[i]*p[j+1]-p[j]*p[i+1];
            let cross = (p[j]-p[i])*(p[k+1]-p[j+1])-(p[j+1]-p[i+1])*(p[k]-p[j]);
            convex &= cross > (w*h/25) as i32;
        }
        // Reject narrow streaks, partial sheets and irregular light patches.
        let area = twice_area.max(0) as usize / 2;
        if convex && area > w*h/7 && area < w*h*96/100 && n*10 >= area*6 && n*10 <= area*12 {
            largest = n;
            result = Some(p);
        }
    }
    result
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn perspective_and_text() {
        let mut image = vec![40; 160*200];
        for y in 20..=180 {
            for x in 30-(y-20)/16..=129+(y-20)/16 {
                image[y*160+x] = if y%9 == 0 && (45..118).contains(&x) {20} else {228};
            }
        }
        assert_eq!(detect(&image,160,200),Some([30,20,129,20,139,180,20,180]));
    }
    #[test]
    fn ignore_small_highlights() {
        let mut image = vec![55;10000];
        for y in 10..=89 { image[y*100+10..y*100+90].fill(200); }
        image[1] = 255;
        assert_eq!(detect(&image,100,100),Some([10,10,89,10,89,89,10,89]));
    }
    #[test]
    fn uncertain_or_invalid_input() {
        assert_eq!(detect(&[238;10000],100,100),None);
        assert_eq!(detect(&[0;100],100,100),None);
        assert_eq!(detect(&[],usize::MAX,0),None);
        let mut low = vec![201;10000];
        for y in 10..90 { low[y*100+10..y*100+90].fill(216); }
        assert_eq!(detect(&low,100,100),None);
    }
}
