//! Pure WOL HTML parsing (port of the parsing half of
//! `src/server/MeetingData.ps1` + `Get-WeekendWatchtower`/`Get-WeekendMeeting`
//! in `Meetings.ps1`; see `docs/REFRESH-SPEC.md`).
//!
//! No network, no disk: callers fetch HTML and resolve media/songs/covers.
//! Returned `Value`s follow the `state.meeting` / `program[]` shape; fields
//! that need I/O (`imagePath`, `study`, `images`, `media`, `videoUrl`,
//! `videoPoster`, song durations) are present but empty/null, exactly as a
//! part with no resolved media looks in PowerShell. Unresolved media found
//! in the HTML is exposed as `mediaCandidates` (per midweek part and on the
//! weekend `watchtower`), and study-part `/wol/pc/` links as `studyLinks`,
//! for the caller to resolve/download.

use regex::Regex;
use serde_json::{json, Value};
use std::sync::OnceLock;

/// Semantic patterns/labels from `config/source-languages.json` for one
/// language. Kept as data so pt/en (and future profiles) share the parser.
#[derive(Debug, Clone)]
pub struct SourceProfile {
    /// (sectionKey, patterns) in config order, e.g. ("treasures", [...]).
    pub sections: Vec<(String, Vec<String>)>,
    pub study_part_patterns: Vec<String>,
    pub watchtower_study_patterns: Vec<String>,
    pub song_patterns: Vec<String>,
    pub opening_comments_patterns: Vec<String>,
    pub non_program_patterns: Vec<String>,
    pub song_label: String,
    pub objective_label: String,
    pub public_talk_label: String,
    pub public_talk_title: String,
    pub watchtower_study_label: String,
    pub watchtower_study_title: String,
    pub watchtower_name: String,
    pub code: String,
    pub written_language: String,
    /// Operator videoQuality ceiling for downloads (settings).
    pub video_quality: String,
    pub jw_path: String,
    pub wol_path: String,
    pub wol_library: String,
    pub workbook_title: String,
    pub opening_comments_label: String,
    pub song_group_label: String,
    pub study_edition_label: String,
    /// Display month names, January first.
    pub month_names: Vec<String>,
    /// (lowercase name/alias, month 1-12) for issue URL parsing.
    pub month_lookup: Vec<(String, u32)>,
    /// Bimonthly period labels for odd months 1,3,5,7,9,11.
    pub period_pairs: Vec<String>,
    pub catalog_index_path: String,
    pub catalog_current_ids: Vec<String>,
    pub catalog_historical_ids: Vec<String>,
    pub catalog_historical_fallback_ids: Vec<String>,
}

impl SourceProfile {
    pub fn portuguese() -> Self {
        Self {
            sections: vec![
                (
                    "treasures".into(),
                    vec!["TESOUROS DA PALAVRA DE DEUS".into()],
                ),
                (
                    "ministry".into(),
                    vec!["FAÇA SEU MELHOR NO MINISTÉRIO".into()],
                ),
                ("life".into(), vec!["NOSSA VIDA CRISTÃ".into()]),
            ],
            study_part_patterns: vec![r"Estudo\s+b[ií]blico".into()],
            watchtower_study_patterns: vec![r"Estudo\s+de\s+A\s+Sentinela".into()],
            song_patterns: vec!["C(?:Â|A)?NTICO".into()],
            opening_comments_patterns: vec![r"Coment[áa]rios\s+iniciais".into()],
            non_program_patterns: vec![
                "C(?:Â|A)?NTICO".into(),
                "Comentários iniciais".into(),
                "Comentários finais".into(),
                "oração".into(),
                "e oração".into(),
            ],
            song_label: "Cântico".into(),
            objective_label: "OBJETIVO".into(),
            public_talk_label: "Discurso Público".into(),
            public_talk_title: "Discurso Público".into(),
            watchtower_study_label: "ESTUDO DE A SENTINELA".into(),
            watchtower_study_title: "Estudo de A Sentinela".into(),
            watchtower_name: "A Sentinela".into(),
            code: "pt".into(),
            written_language: "T".into(),
            video_quality: "720p".into(),
            jw_path: "pt".into(),
            wol_path: "pt/wol".into(),
            wol_library: "r5/lp-t".into(),
            workbook_title: "APOSTILA DA REUNIÃO VIDA E MINISTÉRIO".into(),
            opening_comments_label: "Comentários iniciais".into(),
            song_group_label: "Cânticos".into(),
            study_edition_label: "Edição de estudo".into(),
            month_names: [
                "janeiro",
                "fevereiro",
                "março",
                "abril",
                "maio",
                "junho",
                "julho",
                "agosto",
                "setembro",
                "outubro",
                "novembro",
                "dezembro",
            ]
            .iter()
            .map(|m| m.to_string())
            .collect(),
            month_lookup: [
                ("janeiro", 1),
                ("fevereiro", 2),
                ("março", 3),
                ("marco", 3),
                ("abril", 4),
                ("maio", 5),
                ("junho", 6),
                ("julho", 7),
                ("agosto", 8),
                ("setembro", 9),
                ("outubro", 10),
                ("novembro", 11),
                ("dezembro", 12),
            ]
            .iter()
            .map(|(m, n)| (m.to_string(), *n))
            .collect(),
            period_pairs: [
                "Janeiro–fevereiro",
                "Março–abril",
                "Maio–junho",
                "Julho–agosto",
                "Setembro–outubro",
                "Novembro–dezembro",
            ]
            .iter()
            .map(|m| m.to_string())
            .collect(),
            catalog_index_path: "pt/wol/library/r5/lp-t/todas-as-publicações/índice".into(),
            catalog_current_ids: vec!["1200270068".into(), "1200270070".into()],
            catalog_historical_ids: vec!["1200106368".into(), "1200106367".into()],
            catalog_historical_fallback_ids: Vec::new(),
        }
    }

    pub fn english() -> Self {
        Self {
            sections: vec![
                (
                    "treasures".into(),
                    vec!["TREASURES FROM GOD['’]S WORD".into()],
                ),
                (
                    "ministry".into(),
                    vec!["APPLY YOURSELF TO THE FIELD MINISTRY".into()],
                ),
                ("life".into(), vec!["LIVING AS CHRISTIANS".into()]),
            ],
            study_part_patterns: vec![r"Congregation\s+Bible\s+Study".into()],
            watchtower_study_patterns: vec![r"Watchtower\s+Study".into()],
            song_patterns: vec!["SONG".into()],
            opening_comments_patterns: vec![r"Opening\s+Comments".into()],
            non_program_patterns: vec![
                "SONG".into(),
                "Opening Comments".into(),
                "Concluding Comments".into(),
                "Prayer".into(),
                "and Prayer".into(),
            ],
            song_label: "Song".into(),
            objective_label: "OBJECTIVE".into(),
            public_talk_label: "Public Talk".into(),
            public_talk_title: "Public Talk".into(),
            watchtower_study_label: "WATCHTOWER STUDY".into(),
            watchtower_study_title: "Watchtower Study".into(),
            watchtower_name: "The Watchtower".into(),
            code: "en".into(),
            written_language: "E".into(),
            video_quality: "720p".into(),
            jw_path: "en".into(),
            wol_path: "en/wol".into(),
            wol_library: "r1/lp-e".into(),
            workbook_title: "LIFE AND MINISTRY MEETING WORKBOOK".into(),
            opening_comments_label: "Opening Comments".into(),
            song_group_label: "Songs".into(),
            study_edition_label: "Study Edition".into(),
            month_names: [
                "January",
                "February",
                "March",
                "April",
                "May",
                "June",
                "July",
                "August",
                "September",
                "October",
                "November",
                "December",
            ]
            .iter()
            .map(|m| m.to_string())
            .collect(),
            month_lookup: [
                "january",
                "february",
                "march",
                "april",
                "may",
                "june",
                "july",
                "august",
                "september",
                "october",
                "november",
                "december",
            ]
            .iter()
            .enumerate()
            .map(|(i, m)| (m.to_string(), i as u32 + 1))
            .collect(),
            period_pairs: [
                "January–February",
                "March–April",
                "May–June",
                "July–August",
                "September–October",
                "November–December",
            ]
            .iter()
            .map(|m| m.to_string())
            .collect(),
            catalog_index_path: "en/wol/library/r1/lp-e/all-publications/index".into(),
            catalog_current_ids: vec!["1200270068".into(), "1200270070".into()],
            catalog_historical_ids: vec!["1200106368".into(), "1200106367".into()],
            catalog_historical_fallback_ids: vec!["1200270068".into(), "1200270070".into()],
        }
    }

    pub fn for_language(code: &str) -> Self {
        if code.eq_ignore_ascii_case("en") {
            Self::english()
        } else {
            Self::portuguese()
        }
    }

    /// Profile from config/source-languages.json when present (disk copy
    /// wins, embedded copy is the packaged-exe fallback), else builtin.
    pub fn from_config(code: &str, config: Option<&Value>) -> Self {
        let embedded: Value = serde_json::from_str(include_str!("../config/source-languages.json"))
            .unwrap_or(json!({}));
        let config = config
            .filter(|c| c["profiles"].is_object())
            .unwrap_or(&embedded);
        let code = code.to_lowercase();
        let Some(raw) = config["profiles"].get(&code) else {
            return Self::for_language(&code);
        };
        let mut profile = Self::for_language(&code);
        let text = |key: &str| raw[key].as_str().unwrap_or("").to_string();
        let list = |value: &Value| {
            value
                .as_array()
                .map(|items| {
                    items
                        .iter()
                        .filter_map(|item| item.as_str().map(str::to_string))
                        .collect::<Vec<_>>()
                })
                .unwrap_or_default()
        };
        profile.code = code;
        for (field, key) in [
            (&mut profile.written_language, "writtenLanguage"),
            (&mut profile.jw_path, "jwPath"),
            (&mut profile.wol_path, "wolPath"),
            (&mut profile.wol_library, "wolLibrary"),
        ] {
            let value = text(key);
            if !value.is_empty() {
                *field = value;
            }
        }
        let labels = &raw["labels"];
        for (field, key) in [
            (&mut profile.workbook_title, "workbookTitle"),
            (&mut profile.public_talk_label, "publicTalk"),
            (&mut profile.watchtower_study_label, "watchtowerStudy"),
            (&mut profile.watchtower_study_title, "watchtowerStudyTitle"),
            (&mut profile.watchtower_name, "watchtowerName"),
            (&mut profile.song_label, "song"),
            (&mut profile.objective_label, "objective"),
        ] {
            if let Some(value) = labels[key].as_str().filter(|v| !v.is_empty()) {
                *field = value.to_string();
            }
        }
        profile.public_talk_title = title_case_label(&profile.public_talk_label);
        let semantic = &raw["semantic"];
        if let Some(sections) = semantic["sections"].as_object() {
            let parsed: Vec<(String, Vec<String>)> = ["treasures", "ministry", "life"]
                .iter()
                .filter_map(|key| {
                    let patterns = list(&semantic["sections"][key]);
                    (!patterns.is_empty()).then(|| (key.to_string(), patterns))
                })
                .collect();
            if parsed.len() == 3 {
                profile.sections = parsed;
            }
            let _ = sections;
        }
        for (field, key) in [
            (&mut profile.study_part_patterns, "studyPartPatterns"),
            (
                &mut profile.watchtower_study_patterns,
                "watchtowerStudyPatterns",
            ),
            (&mut profile.song_patterns, "songPatterns"),
            (
                &mut profile.opening_comments_patterns,
                "openingCommentsPatterns",
            ),
            (&mut profile.non_program_patterns, "nonProgramPatterns"),
        ] {
            let patterns = list(&semantic[key]);
            if !patterns.is_empty() {
                *field = patterns;
            }
        }
        if let Some(months) = raw["monthNames"].as_object() {
            let mut lookup: Vec<(String, u32)> = months
                .iter()
                .filter_map(|(name, number)| {
                    number.as_u64().map(|n| (name.to_lowercase(), n as u32))
                })
                .collect();
            lookup.sort();
            if lookup.len() >= 12 {
                profile.month_lookup = lookup;
                for (name, number) in &profile.month_lookup {
                    if (1..=12).contains(number) && !name.contains("marco") {
                        let mut display = name.clone();
                        if profile.code == "en" {
                            let mut chars = display.chars();
                            if let Some(first) = chars.next() {
                                display = first.to_uppercase().collect::<String>() + chars.as_str();
                            }
                        }
                        profile.month_names[(*number - 1) as usize] = display;
                    }
                }
            }
        }
        let pairs: Vec<String> = ["1", "3", "5", "7", "9", "11"]
            .iter()
            .filter_map(|key| raw["periodPairs"][key].as_str().map(str::to_string))
            .collect();
        if pairs.len() == 6 {
            profile.period_pairs = pairs;
        }
        let catalog = &raw["wolCatalog"];
        if let Some(value) = catalog["indexPath"].as_str().filter(|v| !v.is_empty()) {
            profile.catalog_index_path = value.to_string();
        }
        let ids = |keys: &[&str]| {
            keys.iter()
                .filter_map(|key| catalog[*key].as_str().map(str::to_string))
                .collect::<Vec<_>>()
        };
        let current = ids(&["currentAbbreviationsDocumentId", "currentGuideDocumentId"]);
        if !current.is_empty() {
            profile.catalog_current_ids = current;
        }
        let historical = ids(&[
            "historicalAbbreviationsDocumentId",
            "historicalGuideDocumentId",
        ]);
        if !historical.is_empty() {
            profile.catalog_historical_ids = historical;
        }
        let mut fallback = list(&catalog["historicalFallbackAbbreviationsDocumentIds"]);
        fallback.extend(list(&catalog["historicalFallbackGuideDocumentIds"]));
        profile.catalog_historical_fallback_ids = fallback;
        profile
    }

    pub fn article_prefix(&self) -> String {
        format!("/{}/d/{}/", self.wol_path, self.wol_library)
    }
    pub fn listing_url(&self, year: i64, week: i64) -> String {
        format!(
            "https://wol.jw.org/{}/meetings/{}/{year}/{week}",
            self.wol_path, self.wol_library
        )
    }
    pub fn document_url(&self, document_id: &str) -> String {
        format!(
            "https://wol.jw.org/{}/d/{}/{document_id}",
            self.wol_path, self.wol_library
        )
    }
    pub fn month_number(&self, name: &str) -> Option<u32> {
        let name = name.trim().to_lowercase();
        self.month_lookup
            .iter()
            .find(|(known, _)| *known == name)
            .map(|(_, n)| *n)
    }

    fn section_key(&self, section: &str) -> &str {
        for (key, patterns) in &self.sections {
            if patterns.iter().any(|p| matches_ci(p, section)) {
                return key;
            }
        }
        "neutral"
    }

    fn is_study_part(&self, title_without_number: &str) -> bool {
        self.study_part_patterns
            .iter()
            .any(|p| matches_ci(p, title_without_number))
    }

    /// Default study part whose image + optional data show without the
    /// operator opting in: Watchtower study (weekend) and congregation
    /// Bible study (midweek). Identity comes from id/section/title,
    /// never from merely carrying a `study` object — editing the public
    /// talk creates an empty one and must not turn it into the study.
    pub fn is_default_study_part(&self, meeting_type: &str, part: &Value) -> bool {
        let text = |field: &str| part[field].as_str().unwrap_or("");
        if meeting_type == "weekend" {
            text("id").ends_with("-study")
                || self
                    .watchtower_study_patterns
                    .iter()
                    .any(|p| matches_ci(p, text("section")) || matches_ci(p, text("title")))
        } else {
            let title = text("title");
            let unnumbered = title
                .trim_start()
                .trim_start_matches(|c: char| c.is_ascii_digit())
                .trim_start_matches(['.', ' ', '\t']);
            self.is_study_part(unnumbered)
        }
    }

    fn song_number(&self, text: &str) -> i64 {
        for pattern in &self.song_patterns {
            if let Ok(re) = Regex::new(&format!(r"(?i){pattern}\s*(\d+)")) {
                if let Some(caps) = re.captures(text) {
                    if let Ok(number) = caps[1].parse() {
                        return number;
                    }
                }
            }
        }
        0
    }
}

fn matches_ci(pattern: &str, text: &str) -> bool {
    Regex::new(&format!("(?i){pattern}"))
        .map(|re| re.is_match(text))
        .unwrap_or(false)
}

fn re(pattern: &str) -> Regex {
    Regex::new(pattern).expect("static regex")
}

/// `ConvertTo-PlainText` (Util.ps1): drop script/style, tags -> space,
/// HTML-decode, collapse whitespace (incl. NBSP).
pub fn plain_text(html: &str) -> String {
    static SCRIPT: OnceLock<Regex> = OnceLock::new();
    static BR: OnceLock<Regex> = OnceLock::new();
    static TAG: OnceLock<Regex> = OnceLock::new();
    let text = SCRIPT
        .get_or_init(|| re(r"(?is)<(script|style)\b[^>]*>.*?</(script|style)>"))
        .replace_all(html, " ");
    let text = BR
        .get_or_init(|| re(r"(?is)<br\s*/?>"))
        .replace_all(&text, " ");
    let text = TAG
        .get_or_init(|| re(r"(?is)<[^>]+>"))
        .replace_all(&text, " ");
    let text = decode_entities(&text);
    text.split_whitespace().collect::<Vec<_>>().join(" ")
}

fn decode_entities(text: &str) -> String {
    static ENTITY: OnceLock<Regex> = OnceLock::new();
    ENTITY
        .get_or_init(|| re(r"&(#x[0-9a-fA-F]+|#\d+|[a-zA-Z][a-zA-Z0-9]+);"))
        .replace_all(text, |caps: &regex::Captures<'_>| {
            let body = &caps[1];
            let decoded = if let Some(hex) = body.strip_prefix("#x") {
                u32::from_str_radix(hex, 16).ok().and_then(char::from_u32)
            } else if let Some(dec) = body.strip_prefix('#') {
                dec.parse().ok().and_then(char::from_u32)
            } else {
                named_entity(body)
            };
            decoded
                .map(|c| c.to_string())
                .unwrap_or_else(|| caps[0].to_string())
        })
        .into_owned()
}

fn named_entity(name: &str) -> Option<char> {
    Some(match name {
        "amp" => '&',
        "lt" => '<',
        "gt" => '>',
        "quot" => '"',
        "apos" => '\'',
        "nbsp" => '\u{a0}',
        "ndash" => '–',
        "mdash" => '—',
        "hellip" => '…',
        "lsquo" => '‘',
        "rsquo" => '’',
        "ldquo" => '“',
        "rdquo" => '”',
        "laquo" => '«',
        "raquo" => '»',
        "copy" => '©',
        "reg" => '®',
        "trade" => '™',
        "middot" => '·',
        "bull" => '•',
        "deg" => '°',
        "eacute" => 'é',
        "Eacute" => 'É',
        "aacute" => 'á',
        "Aacute" => 'Á',
        "iacute" => 'í',
        "oacute" => 'ó',
        "uacute" => 'ú',
        "agrave" => 'à',
        "acirc" => 'â',
        "ecirc" => 'ê',
        "ocirc" => 'ô',
        "atilde" => 'ã',
        "otilde" => 'õ',
        "ccedil" => 'ç',
        "Ccedil" => 'Ç',
        _ => return None,
    })
}

/// All document ids linked from a listing page, in order, deduplicated.
/// `article_prefix` is e.g. `/pt/wol/d/r5/lp-t/`.
#[allow(dead_code)]
pub fn extract_docids(listing_html: &str, article_prefix: &str) -> Vec<String> {
    let pattern = format!(r#"href="{}(\d+)""#, regex::escape(article_prefix));
    let mut ids: Vec<String> = Vec::new();
    for caps in re(&pattern).captures_iter(listing_html) {
        let id = caps[1].to_string();
        if !ids.contains(&id) {
            ids.push(id);
        }
    }
    ids
}

/// Midweek article candidates from the listing, best first.
///
/// Root cause of the "formato da página do programa mudou" error on
/// atypical weeks (Memorial/assembly/convention dates picked from the
/// hub, or a future week whose workbook is not out yet): the old code
/// took the FIRST document link in the listing (its `class="today"`
/// anchor regex never matches — WOL puts `today`/`pub-mwb` on the
/// parent `<li>`, not the `<a>`). On a normal week the first link is
/// the workbook, but on special weeks another article (Memorial,
/// Watchtower study, other publications) can come first, so the
/// midweek parser received the wrong article and reported a format
/// change. Candidates are therefore ranked: workbook container
/// (`pub-mwb`/`docClass-106`) first, then links under the
/// Life-and-Ministry heading, then the rest (Watchtower study link
/// excluded); the caller tries each until one parses as a program.
pub fn midweek_article_candidates(listing_html: &str, profile: &SourceProfile) -> Vec<String> {
    let prefix = profile.article_prefix();
    let href_re = re(&format!(r#"href="({}\d+)""#, regex::escape(&prefix)));
    let heading_re = re(r"(?is)<h2\b[^>]*>(.*?)</h2>");
    let headings: Vec<(usize, String)> = heading_re
        .captures_iter(listing_html)
        .map(|caps| {
            (
                caps.get(0).unwrap().start(),
                plain_text(&caps[1]).to_lowercase(),
            )
        })
        .collect();
    let watchtower = watchtower_study_link(listing_html, profile).map(|(href, _)| href);
    let mut ranked: Vec<(u8, usize, String)> = Vec::new();
    for (order, caps) in href_re.captures_iter(listing_html).enumerate() {
        let href = caps[1].to_string();
        if ranked.iter().any(|(_, _, known)| *known == href) {
            continue;
        }
        if watchtower.as_deref() == Some(href.as_str()) {
            continue;
        }
        let start = caps.get(0).unwrap().start();
        // The container <li> right before the anchor carries pub-mwb.
        let mut from = start.saturating_sub(600);
        while from < start && !listing_html.is_char_boundary(from) {
            from += 1;
        }
        let before = &listing_html[from..start];
        let workbook = before.contains("pub-mwb") || before.contains("docClass-106");
        let section = headings
            .iter()
            .rev()
            .find(|(at, _)| *at < start)
            .map(|(_, text)| text.as_str())
            .unwrap_or("");
        let ministry = section.contains("minist");
        let rank = if workbook {
            0
        } else if ministry {
            1
        } else {
            2
        };
        ranked.push((rank, order, href));
    }
    ranked.sort_by_key(|(rank, order, _)| (*rank, *order));
    ranked.into_iter().map(|(_, _, href)| href).collect()
}

/// Watchtower study link from the listing: first `/d/.../<docid>` link inside
/// the block after the study `h2` (Get-WeekendWatchtower).
/// Returns (href, docid).
pub fn watchtower_study_link(
    listing_html: &str,
    profile: &SourceProfile,
) -> Option<(String, String)> {
    let heading_re = re(r"(?is)<h2\b[^>]*>(.*?)</h2>");
    let link_re = re(r#"(?is)href\s*=\s*["']([^"']*/d/[^"']*/[^"']*/(\d+)(?:[?#][^"']*)?)["']"#);
    for pattern in &profile.watchtower_study_patterns {
        for heading in heading_re.captures_iter(listing_html) {
            let text = plain_text(&heading[1]);
            if !matches_ci(pattern, &text) {
                continue;
            }
            let rest = &listing_html[heading.get(0).unwrap().end()..];
            let block_end = re(r"(?is)<h2\b")
                .find(rest)
                .map(|m| m.start())
                .unwrap_or(rest.len());
            if let Some(link) = link_re.captures(&rest[..block_end]) {
                return Some((link[1].to_string(), link[2].to_string()));
            }
        }
    }
    None
}

/// "Cântico 15 e oração | Comentários iniciais (1 min.)" -> 60; 0 if absent.
pub fn opening_comments_seconds(html: &str, profile: &SourceProfile) -> i64 {
    let block_re = re(r"(?is)<(?:p|h[1-4])\b[^>]*>(.*?)</(?:p|h[1-4])>");
    for pattern in &profile.opening_comments_patterns {
        let Ok(minutes_re) = Regex::new(&format!(
            r"(?i){pattern}[^()]*\(\s*(\d+)\s*(?:min|minutos|minutes)"
        )) else {
            continue;
        };
        for block in block_re.captures_iter(html) {
            let text = plain_text(&block[1]);
            if let Some(caps) = minutes_re.captures(&text) {
                if let Ok(minutes) = caps[1].parse::<i64>() {
                    return minutes * 60;
                }
            }
        }
    }
    0
}

/// Context around a media tag (`Get-SourceMediaContext`, ±12000 chars):
/// enclosing paragraph (+ `data-pid`), nearest figcaption/caption and the
/// last h2-h6 heading before the tag.
struct MediaContext {
    paragraph: String,
    reference_text: String,
    caption: String,
    group_title: String,
}

fn char_floor(text: &str, mut index: usize) -> usize {
    index = index.min(text.len());
    while index > 0 && !text.is_char_boundary(index) {
        index -= 1;
    }
    index
}

fn char_ceil(text: &str, mut index: usize) -> usize {
    index = index.min(text.len());
    while index < text.len() && !text.is_char_boundary(index) {
        index += 1;
    }
    index
}

fn media_context(html: &str, index: usize, length: usize) -> MediaContext {
    static PARAGRAPH: OnceLock<Regex> = OnceLock::new();
    static CAPTION: OnceLock<Regex> = OnceLock::new();
    static HEADING: OnceLock<Regex> = OnceLock::new();
    let start = char_floor(html, index.saturating_sub(12000));
    let end = char_ceil(html, index + length.max(1) + 12000);
    let window = &html[start..end];
    let relative = index - start;

    let (mut paragraph, mut reference_text) = (String::new(), String::new());
    let paragraph_re = PARAGRAPH.get_or_init(|| re(r"(?is)<p\b([^>]*)>(.*?)</p>"));
    for caps in paragraph_re.captures_iter(window) {
        let whole = caps.get(0).unwrap();
        if whole.start() <= relative && whole.end() >= relative {
            reference_text = plain_text(&caps[2]);
            let attrs = tag_attributes(&caps[1]);
            paragraph = attr(&attrs, &["data-pid", "id"]).to_string();
            break;
        }
    }
    // PowerShell takes the first caption in the window; nearest is the same
    // for a lone figure and correct when several figures share the window.
    let caption_re = CAPTION
        .get_or_init(|| re(r"(?is)<(?:figcaption|caption)\b[^>]*>(.*?)</(?:figcaption|caption)>"));
    let caption = caption_re
        .captures_iter(window)
        .min_by_key(|caps| caps.get(0).unwrap().start().abs_diff(relative))
        .map(|caps| plain_text(&caps[1]))
        .unwrap_or_default();
    let heading_re = HEADING.get_or_init(|| re(r"(?is)<h[2-6]\b[^>]*>(.*?)</h[2-6]>"));
    let group_title = heading_re
        .captures_iter(window)
        .filter(|caps| caps.get(0).unwrap().start() < relative)
        .last()
        .map(|caps| plain_text(&caps[1]))
        .unwrap_or_default();
    MediaContext {
        paragraph,
        reference_text,
        caption,
        group_title,
    }
}

/// Attributes of one tag as (lowercased name, entity-decoded value) pairs.
fn tag_attributes(attributes: &str) -> Vec<(String, String)> {
    static ATTRIBUTE: OnceLock<Regex> = OnceLock::new();
    ATTRIBUTE
        .get_or_init(|| re(r#"([a-zA-Z][a-zA-Z0-9:-]*)\s*=\s*(?:"([^"]*)"|'([^']*)')"#))
        .captures_iter(attributes)
        .map(|caps| {
            let value = caps.get(2).or_else(|| caps.get(3)).unwrap().as_str();
            (
                caps[1].to_ascii_lowercase(),
                decode_entities(value).trim().to_string(),
            )
        })
        .collect()
}

/// First non-empty attribute among `names`, in order
/// (`Get-SourceHtmlAttribute`).
fn attr<'a>(attributes: &'a [(String, String)], names: &[&str]) -> &'a str {
    for name in names {
        if let Some((_, value)) = attributes.iter().find(|(key, _)| key == name) {
            if !value.is_empty() {
                return value;
            }
        }
    }
    ""
}

fn percent_decode(value: &str) -> String {
    let bytes = value.as_bytes();
    let mut decoded = Vec::with_capacity(bytes.len());
    let mut index = 0;
    while index < bytes.len() {
        if bytes[index] == b'%'
            && index + 2 < bytes.len()
            && bytes[index + 1].is_ascii_hexdigit()
            && bytes[index + 2].is_ascii_hexdigit()
        {
            let hex = std::str::from_utf8(&bytes[index + 1..index + 3]).unwrap();
            decoded.push(u8::from_str_radix(hex, 16).unwrap());
            index += 3;
        } else {
            decoded.push(bytes[index]);
            index += 1;
        }
    }
    String::from_utf8_lossy(&decoded).into_owned()
}

/// Resolve `raw` against `source_url` (PowerShell `[uri]::new(base, raw)`);
/// root-relative paths without a usable base fall back to wol.jw.org.
fn resolve_url(raw: &str, source_url: &str) -> String {
    let raw = raw.trim();
    let lower = raw.to_ascii_lowercase();
    if lower.starts_with("https://") || lower.starts_with("http://") {
        return raw.to_string();
    }
    if let Some(rest) = raw.strip_prefix("//") {
        return format!("https://{rest}");
    }
    let origin = source_url
        .find("://")
        .and_then(|scheme_end| {
            let rest = &source_url[scheme_end + 3..];
            let host_end = rest.find('/').unwrap_or(rest.len());
            (host_end > 0).then(|| source_url[..scheme_end + 3 + host_end].to_string())
        })
        .unwrap_or_else(|| "https://wol.jw.org".to_string());
    if raw.starts_with('/') {
        return format!("{origin}{raw}");
    }
    if source_url.is_empty() {
        return raw.to_string();
    }
    let base = source_url.split(['?', '#']).next().unwrap_or(source_url);
    let directory = base.rfind('/').map(|slash| &base[..=slash]).unwrap_or("");
    let joined = format!("{directory}{raw}");
    let mut segments: Vec<&str> = Vec::new();
    for segment in joined.split('/') {
        match segment {
            "." => {}
            ".." => {
                segments.pop();
            }
            _ => segments.push(segment),
        }
    }
    segments.join("/")
}

/// `Get-SourceSetCandidates`: (url, width) pairs; `Nx` density counts as
/// N*1000 so dimension scoring still orders variants.
fn srcset_candidates(value: &str) -> Vec<(String, i64)> {
    value
        .split(',')
        .filter_map(|entry| {
            let mut parts = entry.split_whitespace();
            let url = parts.next()?.to_string();
            let width = match parts.next() {
                Some(descriptor) if descriptor.ends_with('w') => {
                    descriptor[..descriptor.len() - 1].parse().unwrap_or(0)
                }
                Some(descriptor) if descriptor.ends_with('x') => descriptor[..descriptor.len() - 1]
                    .parse::<f64>()
                    .map(|density| (density * 1000.0) as i64)
                    .unwrap_or(0),
                _ => 0,
            };
            Some((url, width))
        })
        .collect()
}

const BLOCKED_MEDIA_WORDS: [&str; 6] = ["spacer", "pixel", "sprite", "logo", "icon", "thumbnail"];

fn blocked_media_url(raw: &str) -> bool {
    let lower = raw.to_ascii_lowercase();
    lower.starts_with("data:")
        || lower.starts_with("javascript:")
        || BLOCKED_MEDIA_WORDS.iter().any(|word| lower.contains(word))
}

/// Best image source of an `<img>`: data-img-large-src > data-img-src >
/// data-src > src by priority, srcset variants scored by dimension
/// (priority + effective width × height, as in PowerShell).
fn best_image_source(attributes: &[(String, String)]) -> Option<String> {
    let dimension = |name: &str| attr(attributes, &[name]).parse::<i64>().unwrap_or(0);
    let (width, height) = (dimension("width"), dimension("height"));
    let mut sources: Vec<(String, i64, i64)> = Vec::new();
    for (name, priority) in [
        ("data-img-large-src", 400_000_000),
        ("data-img-src", 300_000_000),
        ("data-src", 200_000_000),
        ("src", 100_000_000),
    ] {
        let raw = attr(attributes, &[name]);
        if !raw.is_empty() {
            sources.push((raw.to_string(), priority, width));
        }
    }
    let srcset = attr(attributes, &["data-img-srcset", "data-srcset", "srcset"]);
    for (url, variant_width) in srcset_candidates(srcset) {
        sources.push((url, 150_000_000, variant_width));
    }
    let mut best: Option<(String, i64)> = None;
    for (url, priority, variant_width) in sources {
        if blocked_media_url(&url) {
            continue;
        }
        let score = priority + width.max(variant_width) * height.max(1);
        if best
            .as_ref()
            .is_none_or(|(_, best_score)| score > *best_score)
        {
            best = Some((url, score));
        }
    }
    best.map(|(url, _)| url)
}

/// Nearest official poster image around a video tag
/// (`Get-NearbyOfficialPoster`: ±5000 chars, jw.org/jw-cdn.org/jwpub.org).
fn nearby_poster(html: &str, index: usize, source_url: &str) -> String {
    static IMAGE: OnceLock<Regex> = OnceLock::new();
    let start = char_floor(html, index.saturating_sub(5000));
    let end = char_ceil(html, start + 10000);
    let window = &html[start..end];
    let mut best: Option<(String, usize)> = None;
    for caps in IMAGE
        .get_or_init(|| re(r"(?is)<img\b([^>]*)>"))
        .captures_iter(window)
    {
        let attributes = tag_attributes(&caps[1]);
        let mut raw = attr(
            &attributes,
            &["data-img-large-src", "data-img-src", "data-src", "src"],
        )
        .to_string();
        if raw.is_empty() {
            let srcset = attr(&attributes, &["data-img-srcset", "data-srcset", "srcset"]);
            raw = srcset_candidates(srcset)
                .into_iter()
                .max_by_key(|(_, width)| *width)
                .map(|(url, _)| url)
                .unwrap_or_default();
        }
        if raw.is_empty() || blocked_media_url(&raw) {
            continue;
        }
        let absolute = resolve_url(&raw, source_url);
        let host = absolute
            .strip_prefix("https://")
            .map(|rest| rest.split('/').next().unwrap_or(""))
            .unwrap_or("");
        let official = ["jw.org", "jw-cdn.org", "jwpub.org"]
            .iter()
            .any(|domain| host == *domain || host.ends_with(&format!(".{domain}")));
        if !official {
            continue;
        }
        let distance = (start + caps.get(0).unwrap().start()).abs_diff(index);
        if best
            .as_ref()
            .is_none_or(|(_, best_distance)| distance < *best_distance)
        {
            best = Some((absolute, distance));
        }
    }
    best.map(|(url, _)| url).unwrap_or_default()
}

/// `webpubvid://?pub=…&issue=…&track=…&langwritten=…` -> (pub, issue,
/// track, lang); `None` without pub/track, as in PowerShell.
fn parse_webpubvid(value: &str) -> Option<(String, String, i64, String)> {
    let lower = value.to_ascii_lowercase();
    if !lower.starts_with("webpubvid://") {
        return None;
    }
    let query = value.split_once('?').map(|(_, query)| query).unwrap_or("");
    let (mut publication, mut issue, mut track, mut language) =
        (String::new(), String::new(), 0_i64, String::new());
    for pair in query.split('&') {
        let Some((key, raw)) = pair.split_once('=') else {
            continue;
        };
        let value = percent_decode(raw);
        match percent_decode(key).to_ascii_lowercase().as_str() {
            "pub" => publication = value,
            "publication" if publication.is_empty() => publication = value,
            "issue" => issue = value,
            "track" => track = value.parse().unwrap_or(0),
            "langwritten" | "lang" => language = value,
            _ => {}
        }
    }
    (!publication.is_empty() && track > 0).then_some((publication, issue, track, language))
}

/// Ordered unresolved media candidates in an HTML fragment
/// (`Get-OrderedHtmlMediaCandidates`, without the network resolution):
/// images carry their best absolute `url`; videos carry `pub`/`issue`/
/// `track`/`lang` (from `data-video`) or `jsonUrl` (from `data-jsonurl`)
/// plus a nearby `poster`, with `url` left for the caller to resolve.
/// `sourceOrder` is the tag position in the full document
/// (`base_offset` + position in `html`).
fn media_candidates(html: &str, source_url: &str, base_offset: usize) -> Vec<Value> {
    static TAG: OnceLock<Regex> = OnceLock::new();
    let tag_re = TAG.get_or_init(|| re(r"(?is)<([a-z][a-z0-9:-]*)\b([^>]*)>"));
    let mut candidates: Vec<Value> = Vec::new();
    for caps in tag_re.captures_iter(html) {
        let tag = caps[1].to_ascii_lowercase();
        let attributes = tag_attributes(&caps[2]);
        let has_media_attribute = attributes.iter().any(|(name, _)| {
            matches!(
                name.as_str(),
                "data-video" | "data-jsonurl" | "data-media" | "data-media-url"
            )
        });
        if !matches!(tag.as_str(), "img" | "video" | "source") && !has_media_attribute {
            continue;
        }
        let whole = caps.get(0).unwrap();
        let mut context: Option<MediaContext> = None;
        let mut candidate =
            |kind: &str, url: &str, poster: &str, extra: Value, candidates: &mut Vec<Value>| {
                let context =
                    context.get_or_insert_with(|| media_context(html, whole.start(), whole.len()));
                let alt = attr(&attributes, &["alt", "title", "aria-label"]);
                let description = if !alt.is_empty() {
                    alt.to_string()
                } else if !context.caption.is_empty() {
                    context.caption.clone()
                } else {
                    context.reference_text.clone()
                };
                let mut value = json!({
                    "kind": kind,
                    "url": url,
                    "poster": poster,
                    "title": description,
                    "description": description,
                    "caption": context.caption,
                    "alt": alt,
                    "paragraph": context.paragraph,
                    "referenceText": context.reference_text,
                    "groupTitle": context.group_title,
                    "occurrence": candidates.len() + 1,
                    "sourceOrder": base_offset + whole.start(),
                });
                if let (Some(object), Some(extra)) = (value.as_object_mut(), extra.as_object()) {
                    object.extend(extra.clone());
                }
                candidates.push(value);
            };

        if tag == "img" {
            if let Some(raw) = best_image_source(&attributes) {
                let url = resolve_url(&raw, source_url);
                candidate("image", &url, "", json!({}), &mut candidates);
            }
        }
        let video_raw = attr(&attributes, &["data-video", "data-media"]);
        let mut video_emitted = false;
        if let Some((publication, issue, track, language)) = parse_webpubvid(video_raw) {
            let poster = nearby_poster(html, whole.start(), source_url);
            candidate(
                "video",
                "",
                &poster,
                json!({"pub": publication, "issue": issue, "track": track, "lang": language, "jsonUrl": ""}),
                &mut candidates,
            );
            video_emitted = true;
        }
        let json_raw = attr(&attributes, &["data-jsonurl", "data-json-url"]);
        if !json_raw.is_empty() && !video_emitted {
            let poster = nearby_poster(html, whole.start(), source_url);
            candidate(
                "video",
                "",
                &poster,
                json!({"pub": "", "issue": "", "track": 0, "lang": "",
                       "jsonUrl": resolve_url(json_raw, source_url)}),
                &mut candidates,
            );
        }
    }
    candidates.sort_by_key(|candidate| candidate["sourceOrder"].as_u64().unwrap_or(0));
    candidates
}

/// Absolute `/wol/pc/` study links in a part fragment, deduplicated
/// (`Get-StudyDetails` follows the first; all are kept for the caller).
fn study_links(html: &str) -> Vec<String> {
    static LINK: OnceLock<Regex> = OnceLock::new();
    let mut links: Vec<String> = Vec::new();
    for caps in LINK
        .get_or_init(|| re(r#"(?is)href\s*=\s*["']([^"']*/wol/pc/[^"']+)["']"#))
        .captures_iter(html)
    {
        let url = resolve_url(&decode_entities(&caps[1]), "https://wol.jw.org/");
        if !links.contains(&url) {
            links.push(url);
        }
    }
    links
}

fn empty_part(
    number: usize,
    editorial_order: usize,
    section: &str,
    section_key: &str,
    title: &str,
    duration: &str,
    detail: &str,
) -> Value {
    json!({
        "id": format!("part-{number}"),
        "number": number,
        "editorialOrder": editorial_order,
        "section": section,
        "sectionKey": section_key,
        "title": title,
        "duration": duration,
        "detail": detail,
        "imagePath": "",
        "study": null,
        "images": [],
        "media": [],
        "videoUrl": "",
        "videoPoster": "",
        "mediaCandidates": [],
        "studyLinks": [],
    })
}

fn songs_in(html: &str, profile: &SourceProfile, source_url: &str) -> Vec<Value> {
    let node_re = re(r"(?is)<(?:p|h[23])\b[^>]*>(.*?)</(?:p|h[23])>");
    let mut songs = Vec::new();
    for node in node_re.captures_iter(html) {
        let text = plain_text(&node[1]);
        let number = profile.song_number(&text);
        if number <= 0 {
            continue;
        }
        songs.push(json!({
            "number": number,
            "occurrence": songs.len() + 1,
            "sourceOrder": node.get(0).unwrap().start(),
            "title": format!("{} {number}", profile.song_label),
            "duration": 0,
            "videoUrl": "",
            "videoPoster": "",
            "sourceUrl": source_url,
            "canonicalUrl": "",
        }));
    }
    songs
}

/// Legacy fallback (Add-LegacyMeetingParts): `p.so`/`p.su` items under
/// section headings, used only when no study part was recognized.
fn legacy_parts(
    article_html: &str,
    profile: &SourceProfile,
    source_url: &str,
    parts: &mut Vec<Value>,
) {
    let heading_re = re(r"(?is)<h2\b[^>]*>(.*?)</h2>");
    let sections: Vec<(usize, String)> = heading_re
        .captures_iter(article_html)
        .filter_map(|caps| {
            let text = plain_text(&caps[1]);
            (profile.section_key(&text) != "neutral").then(|| (caps.get(0).unwrap().start(), text))
        })
        .collect();
    let item_re = re(r#"(?is)<p\b[^>]*class="[^"]*\b(?:so|su)\b[^"]*"[^>]*>(.*?)</p>"#);
    let titled_re = re(r"^(.+?)(?::|\s+)\(([^)]+)\)\s*(.*)$");
    let colon_re = re(r"^(.+?):\s*(.*)$");
    let trailing_re = re(r"\(([^)]+)\)\s*(.*)$");
    let items: Vec<_> = item_re.captures_iter(article_html).collect();
    for (item_index, item) in items.iter().enumerate() {
        let start = item.get(0).unwrap().start();
        let Some((_, section)) = sections.iter().rev().find(|(index, _)| *index < start) else {
            continue;
        };
        let raw = plain_text(&item[1]);
        if raw.is_empty()
            || profile
                .non_program_patterns
                .iter()
                .any(|p| matches_ci(&format!("^(?:{p})"), &raw))
        {
            continue;
        }
        let (mut title, mut duration, mut detail) = (raw.clone(), String::new(), String::new());
        if let Some(caps) = titled_re.captures(&raw) {
            title = caps[1]
                .trim()
                .trim_end_matches(':')
                .trim_matches([' ', '“', '”', '"'])
                .into();
            duration = caps[2].trim().into();
            detail = caps[3].trim().into();
        } else if let Some(caps) = colon_re.captures(&raw) {
            title = caps[1]
                .trim()
                .trim_end_matches(':')
                .trim_matches([' ', '“', '”', '"'])
                .into();
            detail = caps[2].trim().into();
        } else if let Some(caps) = trailing_re.captures(&raw) {
            duration = caps[1].trim().into();
            title = raw[..caps.get(0).unwrap().start()]
                .trim()
                .trim_end_matches(':')
                .trim_matches([' ', '“', '”', '"'])
                .into();
            detail = caps[2].trim().into();
        }
        if title.is_empty() {
            continue;
        }
        let number = parts.len() + 1;
        let mut part = empty_part(
            number,
            start,
            section,
            profile.section_key(section),
            &format!("{number}. {title}"),
            &duration,
            &detail,
        );
        // Media between this item and the next item/section heading.
        let content_end = items
            .get(item_index + 1)
            .map(|next| next.get(0).unwrap().start())
            .into_iter()
            .chain(
                sections
                    .iter()
                    .map(|(index, _)| *index)
                    .filter(|index| *index > start),
            )
            .min()
            .unwrap_or(article_html.len());
        part["mediaCandidates"] = json!(media_candidates(
            &article_html[start..content_end],
            source_url,
            start
        ));
        if profile.is_study_part(&title) {
            part["studyLinks"] = json!(study_links(&article_html[start..content_end]));
        }
        parts.push(part);
    }
}

/// Parse the midweek article into the `state.meeting` fields that come from
/// HTML alone. Errors mirror PowerShell's format-changed throw.
pub fn parse_midweek(
    article_html: &str,
    profile: &SourceProfile,
    source_url: &str,
) -> Result<Value, String> {
    let date_range = re(r"(?is)<h1\b[^>]*>(.*?)</h1>")
        .captures(article_html)
        .map(|caps| plain_text(&caps[1]))
        .unwrap_or_default();
    let heading_re = re(r"(?is)<h([23])\b[^>]*>(.*?)</h[23]>");
    let headings: Vec<_> = heading_re.captures_iter(article_html).collect();
    let numbered_re = re(r"^\d+\.\s+");
    let detail_re = re(r"^\(([^)]+)\)\s*(.*)$");
    let paragraph_re = re(r"(?is)<p\b[^>]*>(.*?)</p>");

    let mut bible_reading = String::new();
    let mut section = String::new();
    let mut parts: Vec<Value> = Vec::new();
    // Media between a section (or song) heading and the next numbered
    // part heading belongs to that part: the workbook prints the first
    // part's figure above its title, right after the section heading
    // (2026-W51 fixture: img at 15536, part 1 heading at 15743), and
    // slicing only after the title silently dropped it from both
    // "exibir parte" and the media overview.
    let mut orphan_start: Option<usize> = None;
    for (index, heading) in headings.iter().enumerate() {
        let text = plain_text(&heading[2]);
        if profile.section_key(&text) != "neutral" {
            section = text;
            orphan_start = Some(heading.get(0).unwrap().end());
            continue;
        }
        if &heading[1] == "2" {
            if bible_reading.is_empty() {
                bible_reading = text;
            }
            orphan_start = Some(heading.get(0).unwrap().end());
            continue;
        }
        if !numbered_re.is_match(&text) {
            orphan_start = Some(heading.get(0).unwrap().end());
            continue;
        }
        let content_start = heading.get(0).unwrap().end();
        let content_end = headings
            .get(index + 1)
            .map(|next| next.get(0).unwrap().start())
            .unwrap_or(article_html.len());
        let content = &article_html[content_start..content_end];
        let raw_detail = paragraph_re
            .captures(content)
            .map(|caps| plain_text(&caps[1]))
            .unwrap_or_default();
        let (duration, detail) = match detail_re.captures(&raw_detail) {
            Some(caps) => (caps[1].trim().to_string(), caps[2].trim().to_string()),
            None => (String::new(), raw_detail),
        };
        let number = parts.len() + 1;
        let mut part = empty_part(
            number,
            content_start,
            &section,
            profile.section_key(&section),
            &text,
            &duration,
            &detail,
        );
        let mut candidates = match orphan_start.take() {
            Some(start) if start < heading.get(0).unwrap().start() => media_candidates(
                &article_html[start..heading.get(0).unwrap().start()],
                source_url,
                start,
            ),
            _ => Vec::new(),
        };
        candidates.extend(media_candidates(content, source_url, content_start));
        part["mediaCandidates"] = json!(candidates);
        if profile.is_study_part(numbered_re.replace(&text, "").trim()) {
            part["studyLinks"] = json!(study_links(content));
        }
        parts.push(part);
    }

    let has_study = parts.iter().any(|part| {
        let title = part["title"].as_str().unwrap_or("");
        profile.is_study_part(numbered_re.replace(title, "").trim())
    });
    if !has_study {
        legacy_parts(article_html, profile, source_url, &mut parts);
    }

    if date_range.is_empty() || bible_reading.is_empty() || parts.is_empty() {
        return Err("O formato da página do programa mudou e não pôde ser interpretado.".into());
    }
    Ok(json!({
        "type": "midweek",
        "dateRange": date_range,
        "bibleReading": bible_reading.to_uppercase(),
        "sourceUrl": source_url,
        "program": parts,
        "songs": songs_in(article_html, profile, source_url),
        "openingCommentsSeconds": opening_comments_seconds(article_html, profile),
        "watchtower": null,
    }))
}

const EDITORIAL_COLORS: [(&str, &str); 5] = [
    ("brown-500", "#6e4635"),
    ("blue-500", "#3d617f"),
    ("green-500", "#4b6b55"),
    ("red-500", "#8b4037"),
    ("purple-500", "#66506f"),
];

/// "DISCURSO PÚBLICO" -> "Discurso Público"; mixed case is kept as-is.
fn title_case_label(label: &str) -> String {
    if label.chars().any(|c| c.is_lowercase()) {
        return label.to_string();
    }
    label
        .split_whitespace()
        .map(|word| {
            let mut chars = word.chars();
            match chars.next() {
                Some(first) => {
                    first.to_uppercase().collect::<String>() + &chars.as_str().to_lowercase()
                }
                None => String::new(),
            }
        })
        .collect::<Vec<_>>()
        .join(" ")
}

/// Parse the Watchtower study article + build the synthetic weekend program
/// (talk 30 min, study 60 min). `date_range`/`bible_reading` composition and
/// cover/media resolution stay with the caller, as in PowerShell.
pub fn parse_weekend(
    article_html: &str,
    year: i64,
    week: i64,
    doc_id: &str,
    source_url: &str,
    profile: &SourceProfile,
) -> Result<Value, String> {
    let title = re(r"(?is)<h1[^>]*>(.*?)</h1>")
        .captures(article_html)
        .map(|caps| plain_text(&caps[1]))
        .unwrap_or_default();
    if title.is_empty() {
        return Err("O título do estudo não pôde ser identificado.".into());
    }
    let (article, article_offset) = re(r"(?is)<article\b[^>]*>(.*?)</article>")
        .captures(article_html)
        .map(|caps| (caps[1].to_string(), caps.get(1).unwrap().start()))
        .unwrap_or_else(|| (article_html.to_string(), 0));
    let paragraphs: Vec<String> = re(r"(?is)<p\b[^>]*>(.*?)</p>")
        .captures_iter(&article)
        .map(|caps| plain_text(&caps[1]))
        .collect();
    let objective = paragraphs
        .iter()
        .position(|p| p == &profile.objective_label)
        .and_then(|index| paragraphs.get(index + 1))
        .cloned()
        .unwrap_or_default();
    let scripture_re = re(r#"^[“"].+[”"]\s*[—-]"#);
    let scripture = paragraphs
        .iter()
        .find(|p| scripture_re.is_match(p))
        .cloned()
        .unwrap_or_default();
    let theme_class = re(r"du-bgColor--([a-z]+-\d+)")
        .captures(article_html)
        .map(|caps| caps[1].to_string())
        .unwrap_or_default();
    let editorial_color = EDITORIAL_COLORS
        .iter()
        .find(|(class, _)| *class == theme_class)
        .map(|(_, color)| *color)
        .unwrap_or("");

    // Image + optional study data show by default on the Watchtower
    // study (operator can turn them off per part); QR is manual-only
    // (display.qr false, seeded nowhere). Part titles are the numbered
    // defaults; the article title stays in study.title/optional data.
    let display = json!({
        "title": true, "duration": true, "detail": true,
        "image": true, "study": true, "qr": false,
    });
    let prefix = format!("weekend-{year}-{week}");
    let program = json!([
        {
            "id": format!("{prefix}-talk"), "number": 1,
            "section": profile.public_talk_label, "sectionKey": "neutral",
            "title": format!("1. {}", profile.public_talk_title), "duration": "30 min",
            "detail": "", "imagePath": "", "study": null, "display": display,
        },
        {
            "id": format!("{prefix}-study"), "number": 2,
            "section": profile.watchtower_study_label, "sectionKey": "neutral",
            "title": format!("2. {}", profile.watchtower_study_title), "duration": "60 min", "detail": objective,
            "imagePath": "",
            "study": {
                "book": profile.watchtower_name, "chapter": "", "subject": "",
                "title": title, "sourceUrl": source_url, "documentId": doc_id,
                "imagePath": "", "images": [], "media": [],
            },
            "images": [], "media": [],
            "resourceUrl": source_url, "resourceTitle": title,
            "display": display,
        },
    ]);
    Ok(json!({
        "type": "weekend",
        "bibleReading": scripture,
        "sourceUrl": source_url,
        "program": program,
        "watchtower": {
            "docId": doc_id,
            "title": title,
            "sourceUrl": source_url,
            "issueUrl": "",
            "scripture": scripture,
            "objective": objective,
            "imagePath": "",
            "images": [],
            "media": [],
            "mediaCandidates": media_candidates(&article, source_url, article_offset),
            "coverPath": "",
            "editorialColor": editorial_color,
            "songs": songs_in(&article, profile, source_url),
        },
    }))
}

#[cfg(test)]
mod tests {
    use super::*;

    const LISTING: &str = include_str!("../tests/fixtures/wol/meetings-2026-51-listing.html");
    const MIDWEEK: &str = include_str!("../tests/fixtures/wol/midweek-2026-51-doc-202026407.html");
    const WEEKEND: &str = include_str!("../tests/fixtures/wol/weekend-2026-51-doc-2026602.html");

    #[test]
    fn listing_docids_and_links() {
        assert_eq!(
            extract_docids(LISTING, "/pt/wol/d/r5/lp-t/"),
            vec!["202026407", "2026602"]
        );
        assert_eq!(
            midweek_article_candidates(LISTING, &SourceProfile::portuguese())
                .first()
                .map(String::as_str),
            Some("/pt/wol/d/r5/lp-t/202026407")
        );
        let (href, docid) = watchtower_study_link(LISTING, &SourceProfile::portuguese()).unwrap();
        assert_eq!(docid, "2026602");
        assert!(href.ends_with("/2026602"), "{href}");
    }

    #[test]
    fn midweek_candidates_skip_special_week_articles() {
        // Atypical week: a Memorial/other article and the Watchtower
        // study link precede the workbook in the listing. The old
        // first-link pick fed the wrong article to parse_midweek,
        // which surfaced as "formato da página do programa mudou".
        let listing = r#"<h2>Celebração da morte de Jesus</h2>
            <li class="todayItem pub-wt docId-1102016006"><a href="/pt/wol/d/r5/lp-t/1102016006">Celebração</a></li>
            <h2>Vida e Ministério</h2>
            <li class="todayItem today pub-mwb docId-202026407 docClass-106"><a href="/pt/wol/d/r5/lp-t/202026407">14-20 de dezembro</a></li>
            <h2>Estudo de A Sentinela</h2>
            <li class="todayItem publicationCitation pub-w docId-2026602"><a href="/pt/wol/d/r5/lp-t/2026602">Estudo</a></li>"#;
        let profile = SourceProfile::portuguese();
        let candidates = midweek_article_candidates(listing, &profile);
        assert_eq!(
            candidates.first().map(String::as_str),
            Some("/pt/wol/d/r5/lp-t/202026407")
        );
        assert!(
            !candidates.iter().any(|h| h.ends_with("/2026602")),
            "watchtower study is never a midweek candidate: {candidates:?}"
        );
        // Workbook not published yet (future hub date): only the
        // Watchtower link exists -> no candidate, honest not-found
        // instead of a bogus format error.
        let future = r#"<h2>Estudo de A Sentinela</h2>
            <li class="pub-w docId-2026602"><a href="/pt/wol/d/r5/lp-t/2026602">Estudo</a></li>"#;
        assert!(midweek_article_candidates(future, &profile).is_empty());
    }

    #[test]
    fn midweek_program() {
        let meeting = parse_midweek(
            MIDWEEK,
            &SourceProfile::portuguese(),
            "https://wol.jw.org/pt/wol/d/r5/lp-t/202026407",
        )
        .unwrap();
        assert_eq!(meeting["dateRange"], "14-20 DE DEZEMBRO");
        assert_eq!(meeting["bibleReading"], "EZEQUIEL 5-6");
        assert_eq!(meeting["openingCommentsSeconds"], 60);
        let program = meeting["program"].as_array().unwrap();
        assert_eq!(program.len(), 8);
        let titles: Vec<&str> = program
            .iter()
            .map(|p| p["title"].as_str().unwrap())
            .collect();
        assert_eq!(
            titles[0],
            "1. Pessoas que adoram ídolos deixam Jeová muito triste"
        );
        assert_eq!(titles[7], "8. Estudo bíblico de congregação");
        let keys: Vec<&str> = program
            .iter()
            .map(|p| p["sectionKey"].as_str().unwrap())
            .collect();
        assert_eq!(
            keys,
            [
                "treasures",
                "treasures",
                "treasures",
                "ministry",
                "ministry",
                "ministry",
                "life",
                "life"
            ]
        );
        for part in program {
            assert!(!part["duration"].as_str().unwrap().is_empty(), "{part}");
            assert_eq!(part["study"], Value::Null);
            assert_eq!(part["images"], json!([]));
        }
        assert_eq!(program[0]["id"], "part-1");
        assert_eq!(program[0]["number"], 1);
        let songs: Vec<i64> = meeting["songs"]
            .as_array()
            .unwrap()
            .iter()
            .map(|s| s["number"].as_i64().unwrap())
            .collect();
        assert_eq!(songs, [49, 153, 133]);
    }

    #[test]
    fn weekend_program() {
        let meeting = parse_weekend(
            WEEKEND,
            2026,
            51,
            "2026602",
            "https://wol.jw.org/pt/wol/d/r5/lp-t/2026602",
            &SourceProfile::portuguese(),
        )
        .unwrap();
        let watchtower = &meeting["watchtower"];
        assert_eq!(
            watchtower["title"],
            "É um privilégio poder participar em milagres modernos!"
        );
        assert!(watchtower["objective"]
            .as_str()
            .unwrap()
            .starts_with("Aumentar nosso apreço"));
        assert!(watchtower["scripture"]
            .as_str()
            .unwrap()
            .contains("1 COR. 3:9"));
        // Corpus theme is cyan-600, outside the PowerShell color map.
        assert_eq!(watchtower["editorialColor"], "");
        let songs: Vec<i64> = watchtower["songs"]
            .as_array()
            .unwrap()
            .iter()
            .map(|s| s["number"].as_i64().unwrap())
            .collect();
        assert_eq!(songs, [143, 154]);
        let program = meeting["program"].as_array().unwrap();
        assert_eq!(program.len(), 2);
        assert_eq!(program[0]["id"], "weekend-2026-51-talk");
        assert_eq!(program[0]["duration"], "30 min");
        assert_eq!(program[0]["title"], "1. Discurso Público");
        assert_eq!(program[0]["section"], "Discurso Público");
        assert_eq!(program[1]["title"], "2. Estudo de A Sentinela");
        assert_eq!(program[1]["study"]["title"], watchtower["title"]);
        assert_eq!(program[1]["display"]["study"], true);
        assert_eq!(program[1]["display"]["image"], true);
        assert_eq!(program[1]["display"]["qr"], false);
        assert_eq!(program[0]["display"]["qr"], false);
        assert_eq!(title_case_label("DISCURSO PÚBLICO"), "Discurso Público");
        assert_eq!(program[1]["id"], "weekend-2026-51-study");
        assert_eq!(program[1]["duration"], "60 min");
        assert_eq!(program[1]["study"]["documentId"], "2026602");
        assert_eq!(program[1]["detail"], watchtower["objective"]);
    }

    #[test]
    fn media_candidate_images() {
        let html = r#"<h4>Grupo A</h4>
            <figure><img src="/img/small.jpg" data-src="/img/mid.jpg"
                data-img-src="/img/large.jpg" data-img-large-src="/img/xl.jpg"
                srcset="/img/a.jpg 400w, /img/b.jpg 1600w" width="800" height="450">
                <figcaption>Legenda da figura</figcaption></figure>
            <img src="/img/logo.png" alt="logo">
            <img src="/img/spacer.gif">
            <p data-pid="7">Texto do parágrafo <img src="rel.jpg" alt="Foto &amp; descrição"></p>
            <img srcset="/img/s.jpg 320w, /img/l.jpg 1280w" width="640" height="360">"#;
        let candidates = media_candidates(html, "https://wol.jw.org/pt/wol/d/r5/lp-t/1", 100);
        assert_eq!(candidates.len(), 3, "{candidates:?}");
        let first = &candidates[0];
        assert_eq!(first["kind"], "image");
        assert_eq!(first["url"], "https://wol.jw.org/img/xl.jpg");
        assert_eq!(first["title"], "Legenda da figura");
        assert_eq!(first["description"], "Legenda da figura");
        assert_eq!(first["caption"], "Legenda da figura");
        assert_eq!(first["alt"], "");
        assert_eq!(first["groupTitle"], "Grupo A");
        assert_eq!(first["occurrence"], 1);
        assert_eq!(
            first["sourceOrder"].as_u64().unwrap() as usize,
            100 + html.find("<img").unwrap()
        );
        let second = &candidates[1];
        assert_eq!(second["url"], "https://wol.jw.org/pt/wol/d/r5/lp-t/rel.jpg");
        assert_eq!(second["title"], "Foto & descrição");
        assert_eq!(second["alt"], "Foto & descrição");
        assert_eq!(second["paragraph"], "7");
        assert_eq!(second["referenceText"], "Texto do parágrafo");
        // srcset-only: widest variant wins the dimension score.
        assert_eq!(candidates[2]["url"], "https://wol.jw.org/img/l.jpg");
        assert_eq!(candidates[2]["occurrence"], 3);
    }

    #[test]
    fn media_candidate_videos() {
        let html = r#"<h4>Vídeo</h4>
            <p data-pid="3">Assista <a data-video="webpubvid://?pub=jwb&amp;issue=201903&amp;track=3&amp;langwritten=T">ao vídeo</a>
            <img src="/img/poster.jpg" alt="Cena"></p>
            <div data-jsonurl="/pt/wol/media/abc.json"></div>
            <a data-video="webpubvid://?pub=jwb">sem track</a>"#;
        let candidates = media_candidates(html, "https://wol.jw.org/pt/wol/d/r5/lp-t/1", 0);
        let kinds: Vec<&str> = candidates
            .iter()
            .map(|c| c["kind"].as_str().unwrap())
            .collect();
        assert_eq!(kinds, ["video", "image", "video"], "{candidates:?}");
        let video = &candidates[0];
        assert_eq!(video["pub"], "jwb");
        assert_eq!(video["issue"], "201903");
        assert_eq!(video["track"], 3);
        assert_eq!(video["lang"], "T");
        assert_eq!(video["url"], "");
        assert_eq!(video["poster"], "https://wol.jw.org/img/poster.jpg");
        assert_eq!(video["paragraph"], "3");
        assert_eq!(video["referenceText"], "Assista ao vídeo");
        assert_eq!(video["groupTitle"], "Vídeo");
        let json_video = &candidates[2];
        assert_eq!(
            json_video["jsonUrl"],
            "https://wol.jw.org/pt/wol/media/abc.json"
        );
        assert_eq!(json_video["poster"], "https://wol.jw.org/img/poster.jpg");
        assert_eq!(json_video["occurrence"], 3);
    }

    #[test]
    fn midweek_media_and_study_links() {
        let html = r#"<h1>14-20 DE DEZEMBRO</h1><h2>EZEQUIEL 5-6</h2>
            <h2>TESOUROS DA PALAVRA DE DEUS</h2>
            <h3>1. Parte um</h3><p>(10 min) Detalhe</p>
            <img data-img-large-src="/img/um.jpg" alt="Um">
            <h2>NOSSA VIDA CRISTÃ</h2>
            <h3>2. Estudo bíblico de congregação</h3><p>(30 min) Livro</p>
            <a href="/pt/wol/pc/r5/lp-t/9/0/0">a</a>
            <a href="/pt/wol/pc/r5/lp-t/9/0/0">dup</a>
            <a href="/pt/wol/pc/r5/lp-t/9/1/0">b</a>"#;
        let meeting = parse_midweek(
            html,
            &SourceProfile::portuguese(),
            "https://wol.jw.org/pt/wol/d/r5/lp-t/9",
        )
        .unwrap();
        let program = meeting["program"].as_array().unwrap();
        assert_eq!(
            program[0]["mediaCandidates"][0]["url"],
            "https://wol.jw.org/img/um.jpg"
        );
        assert_eq!(program[0]["studyLinks"], json!([]));
        assert_eq!(
            program[1]["studyLinks"],
            json!([
                "https://wol.jw.org/pt/wol/pc/r5/lp-t/9/0/0",
                "https://wol.jw.org/pt/wol/pc/r5/lp-t/9/1/0"
            ])
        );
    }

    #[test]
    fn fixture_media_candidates() {
        let meeting = parse_midweek(
            MIDWEEK,
            &SourceProfile::portuguese(),
            "https://wol.jw.org/pt/wol/d/r5/lp-t/202026407",
        )
        .unwrap();
        let program = meeting["program"].as_array().unwrap();
        // Regression (week 50 report, same layout in W51 fixture): the
        // first part's figure sits between the section heading and the
        // part title; it must reach part 1, not vanish.
        let part1 = program[0]["mediaCandidates"].as_array().unwrap();
        assert_eq!(part1.len(), 1, "{part1:?}");
        assert_eq!(part1[0]["kind"], "image");
        assert_eq!(
            part1[0]["url"],
            "https://wol.jw.org/pt/wol/mp/r5/lp-t/mwb26/2026/459"
        );
        assert_eq!(program[5]["mediaCandidates"].as_array().unwrap().len(), 1);
        let part7 = program[6]["mediaCandidates"].as_array().unwrap();
        let kinds: Vec<&str> = part7.iter().map(|c| c["kind"].as_str().unwrap()).collect();
        assert_eq!(kinds, ["image", "video"], "{part7:?}");
        assert_eq!(part7[1]["pub"], "jwb");
        assert_eq!(part7[1]["track"], 3);
        assert_eq!(part7[1]["lang"], "T");
        assert!(part7[1]["poster"]
            .as_str()
            .unwrap()
            .starts_with("https://wol.jw.org/"));
        // The second /wol/pc/ link sits after the closing-comments heading,
        // outside the study part's slice.
        assert_eq!(
            program[7]["studyLinks"],
            json!(["https://wol.jw.org/pt/wol/pc/r5/lp-t/202026407/9/0"])
        );

        let weekend = parse_weekend(
            WEEKEND,
            2026,
            51,
            "2026602",
            "https://wol.jw.org/pt/wol/d/r5/lp-t/2026602",
            &SourceProfile::portuguese(),
        )
        .unwrap();
        let candidates = weekend["watchtower"]["mediaCandidates"].as_array().unwrap();
        assert_eq!(candidates.len(), 2, "{candidates:?}");
        assert!(candidates.iter().all(|c| c["kind"] == "image"));
        assert_eq!(
            candidates[0]["url"],
            "https://wol.jw.org/pt/wol/mp/r5/lp-t/w26/2026/598"
        );
        assert_eq!(weekend["program"][0]["imagePath"], "");
        assert!(weekend["program"][0].get("mediaCandidates").is_none());
    }

    #[test]
    fn plain_text_and_errors() {
        assert_eq!(plain_text("<p>A&nbsp;<b>b</b> &amp; &#231;</p>"), "A b & ç");
        assert!(parse_midweek("<h1>x</h1>", &SourceProfile::portuguese(), "").is_err());
        assert!(
            parse_weekend("<p>x</p>", 2026, 51, "1", "", &SourceProfile::portuguese()).is_err()
        );
    }
}
