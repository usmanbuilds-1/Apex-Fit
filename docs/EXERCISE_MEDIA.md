# Exercise media guides

Apex Fit keeps workout/session data local in Room. Exercise media is deliberately separate so adding or removing images/videos never requires a database migration.

## Free Exercise DB data and instructions

- Source: https://github.com/yuhonas/free-exercise-db
- The repository data is published under the Unlicense, but the upstream project owner has explicitly said the origin/royalty status of the bundled exercise images is unknown.
- `app/src/main/assets/exercise_media.json` may retain upstream source IDs, image-path metadata, and source instructions for mapping/provenance, but Apex Fit does **not** construct, fetch, display, bundle, or claim rights to those image files in production.
- Written exercise instructions remain available independently of image media.
- Only a separately verified START/FINISH image pair with documented commercial-use rights may be added to a production exercise detail screen.
- Image-rights reference: https://github.com/yuhonas/free-exercise-db/issues/2

## YouTube Shorts / videos

`app/src/main/assets/exercise_videos.json` stores curated YouTube embeds separately from the exercise database. Entries may be either a legacy string URL/video ID or a structured record:

```json
{
  "dumbbell-lateral-raise": {
    "video_id": "qpAvhLiy50Y",
    "url": "https://www.youtube.com/shorts/qpAvhLiy50Y",
    "title": "The Perfect Lateral Raise — Do This for Bigger Shoulders",
    "match_type": "fuzzy",
    "match_score": 78,
    "channel": "DEMIC"
  }
}
```

The parser accepts YouTube Shorts URLs, regular watch URLs, `youtu.be` URLs, embed URLs, or raw 11-character YouTube video IDs.

The player is created only after the user taps **Play technique video**. It uses YouTube's privacy-enhanced embed domain, does not autoplay, and does not download or rehost the video.

### DEMIC curation

The November 2026 import started from a 876-row Free Exercise DB to DEMIC Shorts candidate CSV. The raw matcher produced 330 candidates, but Apex Fit does not import every fuzzy result.

Production import rules:

- exact candidates are eligible;
- fuzzy candidates require a match score of at least 65;
- the exercise and video must pass a compatible movement-family gate;
- known misleading variants are explicitly rejected;
- fuzzy stretches are rejected unless manually verified;
- custom Apex exercise aliases inherit a video only through their explicit Free Exercise DB source mapping.

This produced 230 approved Free Exercise DB source exercises and 248 Apex Fit exercise IDs after aliases. Fuzzy videos are labeled **RELATED TECHNIQUE** in the UI rather than represented as exact demonstrations.

Known rejected examples include Kettlebell Thruster → glute-thrust content, Calf Press on Leg Press Machine → generic leg-press content, and Handstand Push-Ups → pike-push-up content.

For production, continue to prefer videos Apex Fit owns or has permission to use. Third-party YouTube content must remain embedded/streamed through YouTube; do not download or bundle the audiovisual content, cover YouTube controls/branding, or gate access to the YouTube video itself behind payment.

## Release provenance review — 2026-11-29
The image-path block is still in force. YouTube playback is opt-in but privacy-enhanced mode is not zero data collection: disclose third-party network activity before loading, link Google privacy and YouTube terms, and reflect this accurately in the hosted app policy and Play Data safety answers. See https://developers.google.com/youtube/terms/developer-policies. Mapping accuracy and ongoing embeddability are separate from rights; the existing 248 mapping count is historical, not a verified current availability claim. No blanket authorization from DEMIC is established here. See RELEASE_ASSET_REGISTER.md for outstanding bundled assets. Do not market the app as having no network activity.