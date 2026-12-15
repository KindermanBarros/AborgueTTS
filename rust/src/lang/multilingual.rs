use regex::Regex;
use std::sync::OnceLock;
use super::{common_preprocess, check_and_add_ending_punctuation, split_sentences_generic, LanguageNormalizer};

pub struct MultilingualNormalizer {
    abbreviations: &'static [&'static str],
    cjk: bool,
}

pub static PORTUGUESE: MultilingualNormalizer = MultilingualNormalizer {
    abbreviations: &["Sr.", "Sra.", "Srta.", "Dr.", "Dra.", "Prof.", "Profa.", "Exmo.", "Exma.", "p.ex."],
    cjk: false,
};
pub static SPANISH: MultilingualNormalizer = MultilingualNormalizer {
    abbreviations: &["Sr.", "Sra.", "Srta.", "Dr.", "Dra.", "Prof.", "Ud.", "Uds.", "D.", "Dña."],
    cjk: false,
};
pub static GERMAN: MultilingualNormalizer = MultilingualNormalizer {
    abbreviations: &["Dr.", "Prof.", "Hr.", "Fr.", "bzw.", "usw.", "z.B.", "d.h."],
    cjk: false,
};
pub static CHINESE: MultilingualNormalizer = MultilingualNormalizer {
    abbreviations: &[],
    cjk: true,
};

impl LanguageNormalizer for MultilingualNormalizer {
    fn preprocess(&self, text: &str) -> String {
        check_and_add_ending_punctuation(common_preprocess(text))
    }

    fn split_sentences(&self, text: &str) -> Vec<String> {
        static LATIN: OnceLock<Regex> = OnceLock::new();
        static CJK: OnceLock<Regex> = OnceLock::new();
        let re = if self.cjk {
            CJK.get_or_init(|| Regex::new(r#"([。！？]+|[.!?]+)([」』）”’"\]]*)\s*"#).unwrap())
        } else {
            LATIN.get_or_init(|| Regex::new(r#"([.!?]+|…+)([”’"»\)\]]*)\s+"#).unwrap())
        };
        split_sentences_generic(text, re, self.abbreviations)
    }

    fn max_chunk_len(&self) -> usize {
        if self.cjk { 120 } else { 300 }
    }

    fn should_wrap_tags(&self) -> bool { true }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::lang::get_normalizer;

    #[test]
    fn latin_abbreviations_and_decimal_numbers() {
        for (lang, input, expected) in [
            ("pt-BR", "A Dra. Maria pagou 3,14. Tudo certo?", "A Dra. Maria pagou 3,14."),
            ("es", "El Dr. Ruiz llegó. ¿Qué pasó?", "El Dr. Ruiz llegó."),
            ("de", "Dr. Müller kam. Alles gut?", "Dr. Müller kam."),
        ] {
            let parts = get_normalizer(lang).split_sentences(input);
            assert_eq!(parts.len(), 2);
            assert_eq!(parts[0].trim(), expected);
        }
    }

    #[test]
    fn chinese_without_spaces() {
        assert_eq!(CHINESE.split_sentences("你好。真的嗎？再見。").len(), 3);
    }
}
