# Keep Video Extraction Strictly Cookie-Free

Video platforms—especially Facebook Reels (`/share/r/`, `/share/v/`, `fb.watch/`, and mobile/web reel URLs)—frequently gate embeds or share redirects behind login prompts, tracking parameters, or session cookies. At the same time, MiddleShare's core privacy commitment guarantees that neither the main app nor the Video Add-on persists source URLs, accounts, or authentication tokens.

We decided to keep all Video Add-on extraction strictly cookie-free and stateless while improving Facebook Reel compatibility through explicit pre-extraction normalization: `FacebookUrls` canonicalizes mobile/tracking URLs and unifies `facebook.com` host matching for site preferences, `FacebookRedirectResolver` performs bounded, host-allowlisted HTTP redirect resolution without storing or sending cookies, `VideoFormat` parses progressive `sd`/`hd` formats cleanly, and `VideoExtractor` classifies private/login/age-restricted failures into clear messages atop pinned `yt-dlp` updates.

## Considered Options

- **Add an in-app WebView sign-in and cookie jar**: would enable downloading private or follower-only reels, but turns MiddleShare into an authenticated session holder, expands credential-storage attack surface, and breaks the stateless, zero-account product boundary.

## Consequences

- Public videos and public Facebook Reels resolve and download without sign-in or cookie injection.
- Private, login-required, or age-restricted videos fail intentionally with a direct explanation instead of prompting users for platform credentials.
