//! Shared Cinemana engine used directly by Android through JNI and by the web server.
//! The API is read-only. Signed media links are never served stale.

pub mod engine;
pub mod models;
pub mod providers;
pub mod security;

pub use engine::{engine, runtime, ApiResponse, Engine, OpenResponse, StreamBody};
pub use models::*;
pub use security::{
    encode_uri, is_public_ip, media_host, rewrite_playlist, safe_media, safe_subtitle,
    valid_cinemana_path,
};

#[cfg(target_os = "android")]
mod android;

#[cfg(test)]
mod tests;
