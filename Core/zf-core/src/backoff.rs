//! Lùi dần khi thử lại. Không dùng số ngẫu nhiên thật: `jitter_seed` do Kotlin đưa vào (vd. `System.nanoTime()`),
//! nên kết quả lặp lại được trong test.

pub const BASE_MS: u64 = 1_000;
pub const MAX_MS: u64 = 60_000;

/// Độ trễ trước lần thử thứ `attempt` (0 = lần thử lại đầu tiên): 1s, 2s, 4s, … tối đa 60s, lệch ±20%.
pub fn delay_ms(attempt: u32, jitter_seed: u64) -> u64 {
    let shift = attempt.min(16);
    let raw = BASE_MS.saturating_mul(1u64 << shift).min(MAX_MS);
    // xorshift64* nhỏ, đủ để rải đều
    let mut x = jitter_seed ^ 0x9E37_79B9_7F4A_7C15;
    x ^= x >> 12;
    x ^= x << 25;
    x ^= x >> 27;
    let r = x.wrapping_mul(0x2545_F491_4F6C_DD1D) >> 33; // 31 bit
    let frac = (r % 4001) as i64 - 2000; // -2000..=2000 (phần vạn)
    let delta = (raw as i64) * frac / 10_000;
    (raw as i64 + delta).max(0) as u64
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn grows_then_caps() {
        let mid = |a| {
            // trung bình trên nhiều seed ≈ giá trị gốc
            let s: u64 = (0..200u64).map(|i| delay_ms(a, i * 7919)).sum();
            s / 200
        };
        assert!((900..=1100).contains(&mid(0)), "{}", mid(0));
        assert!((1800..=2200).contains(&mid(1)));
        assert!((3600..=4400).contains(&mid(2)));
        assert!((48_000..=72_000).contains(&mid(10)));
        assert!(delay_ms(40, 1) <= MAX_MS + MAX_MS / 5);
    }

    #[test]
    fn jitter_bounded_and_deterministic() {
        for a in 0..12 {
            for s in 0..100u64 {
                let d = delay_ms(a, s);
                let raw = (BASE_MS << a.min(16)).min(MAX_MS);
                assert!(d >= raw * 8 / 10 && d <= raw * 12 / 10, "a={a} s={s} d={d}");
                assert_eq!(d, delay_ms(a, s));
            }
        }
    }
}
