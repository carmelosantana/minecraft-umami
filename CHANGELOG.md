# Changelog

All notable changes to Umami are documented here.

## [2.0.0] - 2026-12-13

- Requires a Paper 26.3 server: built against paper-api 26.3, api-version '26.3'.

### Security

- Endpoints must be HTTPS; plain HTTP is only accepted for localhost and private-LAN IPs, with
  a warning. Redirects are no longer followed.
- Removed the trust-all `ignore_ssl_certificates` option. If it is still set, startup warns
  once and ignores it.

### Privacy

- Player ids are now a keyed HMAC-SHA256 pseudonym by default (`privacy.anonymize_players`
  defaults to `true`), salted with a random per-server key stored in
  `plugins/Umami/privacy-salt.key`. This replaces the unsalted 32-bit hash.
- Player IPs are no longer forwarded unless `privacy.forward_ip: true`.
- Player names, killer/victim names and death messages are no longer sent unless
  `privacy.include_player_names: true`.
- The page title is now `api.page_title` instead of the server MOTD.
- README documents every outbound field.

### Fixed

- HTTP errors no longer cause an endless request loop: every attempt counts, only 429, 5xx and
  network errors are retried with capped exponential backoff, a dead endpoint pauses sending
  (30 s doubling to 15 min), and 401/403/404 or a redirect halts sending until reload.
  Warnings are rate-limited.
- Events go through one daemon sender thread with a bounded queue (`api.queue_capacity`,
  default 500) instead of unbounded common-pool tasks; overflow is dropped and counted in
  `/umami status`. The thread stops on disable.
- `/umami reload` now rebuilds listeners and the sender, so setting `enabled: false` stops all
  tracking and sending, and enabling it starts them without a restart.
- Player data is snapshotted on the event thread; the sender thread no longer touches the
  Bukkit API, and the `/umami test` reply is sent on the main thread.
- Session join times are keyed by UUID and always removed on quit, and cleared on disable.
- `keep_inventory` in death events reported the inverse value.

## 1.1.1 - 2026-07-19

### Fixed

- SHA256SUMS.txt now records bare JAR filenames instead of the build-time
  `target/` path, so `sha256sum --check` works against downloaded release assets.

## 1.1.0 - 2026-07-13

### Changed

- Updated the build baseline to Paper 26.1.2 and Java 25.
- Updated Maven compiler and shading plugins for Java 25 bytecode.
- Added GitHub Actions for tests, release JARs, SHA-256 checksums, and tagged releases.
- Made analytics explicitly opt-in and dormant when disabled.\n- Prevented tracking listeners and network clients from starting while disabled.

### Tested

- Paper 26.1.2 build 74
- Geyser 2.11.0
- Floodgate 2.2.5 build 138
- ViaVersion 5.11.0
