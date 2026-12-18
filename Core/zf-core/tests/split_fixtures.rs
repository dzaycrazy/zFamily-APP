//! Đối chiếu `split_text` với kết quả của hàm `splitText` THẬT của server (fixture do tools/gen-android-fixtures.js sinh).
use zf_core::split::split_text;

fn unhex(s: &str) -> String {
    let b: Vec<u8> = (0..s.len() / 2).map(|i| u8::from_str_radix(&s[2 * i..2 * i + 2], 16).unwrap()).collect();
    String::from_utf8(b).unwrap()
}

#[test]
fn matches_server_split_text() {
    let data = include_str!("fixtures/split.tsv");
    let mut n = 0;
    for (ln, line) in data.lines().enumerate() {
        let mut it = line.split('\t');
        let max: usize = it.next().unwrap().parse().unwrap();
        let input = unhex(it.next().unwrap());
        let want: Vec<String> = it.next().unwrap().split(',').map(unhex).collect();
        let got = split_text(&input, max);
        assert_eq!(got, want, "dòng {} (max={}, độ dài UTF-16={})", ln + 1, max, input.encode_utf16().count());
        n += 1;
    }
    assert!(n >= 150, "ít ca quá: {n}");
}
