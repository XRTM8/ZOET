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
    pub ar_title: String,
    pub en_title: String,
    pub other_title: String,
    pub thumbnail: String,
    pub artwork: String,
    pub series_title: String,
    pub source: ProviderKind,
    pub aliases: Vec<String>,
    pub edition: String,
    pub media_type: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub year: String,
    pub rating: String,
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
    pub url: String,
    pub provider: String,
    #[serde(rename = "type", skip_serializing_if = "Option::is_none")]
    pub stream_type: Option<String>,
}

/// An external subtitle track.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct SubtitleTrack {
    pub label: String,
    pub lang: String,
    pub url: String,
}
