//! Strongly typed domain models for ZOET Cinemana media items, episodes, streams, and subtitles.

use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub enum ProviderKind {
    #[serde(rename = "cinemana")]
    Cinemana,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub enum MediaKind {
    #[serde(rename = "series")]
    Series,
    #[serde(rename = "movie")]
    Movie,
    #[serde(rename = "episode")]
    Episode,
}

/// A normalized media card displayed in catalogue, search, or episode lists.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MediaCard {
    pub url: String,
    pub title: String,
    #[serde(default)]
    pub ar_title: String,
    #[serde(default)]
    pub en_title: String,
    #[serde(default)]
    pub other_title: String,
    #[serde(default)]
    pub thumbnail: String,
    #[serde(default)]
    pub artwork: String,
    #[serde(default)]
    pub series_title: String,
    pub source: ProviderKind,
    #[serde(default)]
    pub aliases: Vec<String>,
    #[serde(default)]
    pub edition: String,
    #[serde(default)]
    pub media_type: String,
    #[serde(rename = "type", default)]
    pub kind: String,
    #[serde(default)]
    pub year: String,
    #[serde(default)]
    pub rating: String,
    #[serde(default)]
    pub series_url: String,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub genres: Vec<String>,
    #[serde(default, skip_serializing_if = "String::is_empty")]
    pub episode_num: String,
    #[serde(default, skip_serializing_if = "String::is_empty")]
    pub season: String,
}

/// A playable video stream source (direct MP4 or HLS).
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct StreamSource {
    pub quality: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub height: Option<u32>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub hdr: Option<bool>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub bitrate: Option<u64>,
    pub url: String,
    pub provider: String,
    #[serde(rename = "type", default, skip_serializing_if = "Option::is_none")]
    pub stream_type: Option<String>,
}

/// An external subtitle track.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct SubtitleTrack {
    pub label: String,
    pub lang: String,
    pub url: String,
}
