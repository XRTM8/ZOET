//! Provider adapters and isolation contract.
//!
//! Additional providers must:
//! - use a unique URL prefix (e.g. `cinemana:<id>`)
//! - isolate cache keys by provider id (`<provider>:<endpoint>`)
//! - serve direct non-DRM streams without anti-bot bypasses.

pub mod cinemana;

/// Minimal contract for future isolated media providers.
///
/// Cinemana remains the primary default adapter until any secondary provider
/// passes direct-stream, non-DRM, and stability checks.
#[allow(dead_code)]
pub trait MediaProviderMeta {
    /// Stable lowercase identifier used as URL prefix and cache namespace.
    fn id(&self) -> &'static str;

    /// Returns `true` when `raw_url` belongs to this provider.
    fn owns_url(&self, raw_url: &str) -> bool {
        raw_url
            .trim()
            .strip_prefix(self.id())
            .is_some_and(|rest| rest.starts_with(':'))
    }

    /// Namespaced cache key so providers can never collide in memory cache.
    fn cache_key(&self, endpoint: &str) -> String {
        format!("{}:{endpoint}", self.id())
    }
}

#[allow(dead_code)]
pub struct CinemanaMeta;

impl MediaProviderMeta for CinemanaMeta {
    fn id(&self) -> &'static str {
        "cinemana"
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cinemana_meta_owns_only_prefixed_urls_and_namespaces_cache_keys() {
        let p = CinemanaMeta;
        assert!(p.owns_url("cinemana:12345"));
        assert!(!p.owns_url("vodo:12345"));
        assert!(!p.owns_url("cinemana12345"));
        assert_eq!(p.cache_key("series:1"), "cinemana:series:1");
    }
}
