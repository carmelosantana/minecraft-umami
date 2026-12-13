# 📊 Umami Minecraft Plugin

A powerful analytics plugin that tracks **player activity** through the Umami API, providing server administrators with valuable insights into player behavior and server usage patterns.

- [Features](#features)
- [Tracked Events](#tracked-events)
  - [Player Activity](#player-activity)
- [Installation](#installation)
  - [Plugin Requirements](#plugin-requirements)
  - [Quick Install](#quick-install)
  - [Build from Source](#build-from-source)
- [Configuration](#configuration)
- [Commands](#commands)
  - [Examples](#examples)
- [Permissions](#permissions)
- [Umami Dashboard Integration](#umami-dashboard-integration)
  - [Custom Events](#custom-events)
  - [Event Categories](#event-categories)
- [Privacy \& Security](#privacy--security)
  - [Data Anonymization](#data-anonymization)
  - [Security Best Practices](#security-best-practices)
- [Docker Support](#docker-support)
- [Error Handling](#error-handling)
- [Performance](#performance)
- [Technical Details](#technical-details)
  - [Architecture](#architecture)
  - [Dependencies](#dependencies)
  - [Compatibility](#compatibility)
- [Troubleshooting](#troubleshooting)
  - [Common Issues](#common-issues)
  - [Debug Mode](#debug-mode)
- [Contributing](#contributing)
  - [Developer Quick Start](#developer-quick-start)
- [🎓 Learn AI Powered Plugin Development](#-learn-ai-powered-plugin-development)
  - [What You'll Learn](#what-youll-learn)
  - [Course Topics](#course-topics)
  - [Booking Information](#booking-information)
    - [1-on-1 Coaching Sessions Available](#1-on-1-coaching-sessions-available)
    - [What's Included](#whats-included)
  - [Get Started](#get-started)
- [License](#license)


## Features

- **Comprehensive Player Tracking**: Login/logout, chat, crafting, combat, block interactions
- **Privacy Focused**: Pseudonymous player ids, no IPs or names unless you opt in
- **Asynchronous Processing**: One bounded sender thread; events are dropped, never queued without limit
- **Robust API Client**: Bounded retries with backoff, pauses on a dead endpoint, halts on a bad key
- **Admin Commands**: Easy management and monitoring tools
- **Docker Support**: Ready for containerized deployments

## Tracked Events

### Player Activity

| Event Type | Description | Data Points |
|------------|-------------|-------------|
| 🔐 **Login/Logout** | Player join/leave events | Player id, first join, op, session duration |
| 💬 **Chat Messages** | Public messages | Message length and recipient count (never the text) |
| 🎒 **Item Pickup** | Items collected by players | Item type, quantity |
| 🔨 **Crafting** | Items crafted by players | Item type, quantity |
| ⚔️ **Combat Events** | Player kills and deaths | PvP vs PvE, victim type, XP dropped |

## Installation

### Plugin Requirements

- **Server**: Paper 26.1.2+
- **Umami Instance**: Self-hosted or cloud Umami analytics

### Quick Install

1. Download the latest JAR from releases
2. Place in your server's `plugins/` directory
3. Configure your Umami settings in `plugins/Umami/config.yml`
4. Restart your server
5. Verify data is flowing to your Umami dashboard

### Build from Source

```bash
# Clone the repository
git clone https://github.com/carmelosantana/minecraft-umami
cd minecraft-umami

# Build the plugin
make build

# Install to test server
make install
```

## Configuration

Edit `plugins/Umami/config.yml`, then run `/umami reload` (no restart needed; turning
`enabled` off stops listeners and sending immediately):

```yaml
# Umami Tracker Plugin Configuration
umami:
  # Analytics are opt-in. The plugin stays dormant when disabled.
  # /umami reload applies a change here without a restart.
  enabled: false

  # Umami API Configuration
  api:
    # Must be https://. Plain http:// is only accepted for localhost or private-LAN IPs
    # (127.0.0.0/8, ::1, 10/8, 172.16/12, 192.168/16) and logs a warning.
    endpoint: "https://your-umami-instance.com/api/send"
    website_id: "your-website-id"
    api_key: "your-api-key"
    timeout: 5000 # Request timeout in milliseconds (500-30000)
    retry_attempts: 3 # Total attempts per event, first try included (1-5). Only 429/5xx/network errors are retried.
    retry_delay: 1000 # Base backoff in milliseconds; doubles each retry, capped at 30 s
    queue_capacity: 500 # Pending events kept while sending; extra events are dropped and counted (10-10000)
    page_title: "Minecraft Server" # Page title sent with every event
    # ignore_ssl_certificates was removed: certificates are always verified.

  # Event Tracking Configuration
  tracking:
    # Player Activity Events
    player_login: true
    player_logout: true
    player_chat: true # Only message length and recipient count; never the text
    crafting: true
    player_kills: true
    player_deaths: true
    item_pickup: true
    
    # Server Performance Metrics
    server_performance: true
    player_count: true
    world_stats: false

  # Privacy Settings
  privacy:
    # Send a keyed HMAC-SHA256 pseudonym instead of the raw UUID. The key is a random salt
    # created on first run in plugins/Umami/privacy-salt.key; keep it private and keep it
    # to keep ids stable.
    anonymize_players: true
    # Forward each player's IP to Umami (X-Forwarded-For) so it can show countries.
    forward_ip: false
    # Send player names, killer/victim names and death messages.
    include_player_names: false
    
  # Filtering
  filters:
    ignore_ops: false # Ignore operator activity
    ignore_creative: false # Ignore creative mode players
    min_session_time: 30 # Minimum session time to track (seconds)
    
  # Debug Settings
  debug:
    enabled: false # Enable debug logging
    log_api_calls: false # Log each API call (never logs the key)
    log_events: false # Log each queued event name
```

Keys missing from an older `config.yml` take the safe defaults above (pseudonymous ids, no IP,
no names).

## Commands

| Command | Description | Permission |
|---------|-------------|------------|
| `/umami help` | Show command help | `umami.use` |
| `/umami version` | Display plugin info | `umami.use` |
| `/umami online` | Show current users online | `umami.use` |
| `/umami reload` | Reload configuration | `umami.admin` |
| `/umami status` | Show plugin status and queue info | `umami.admin` |
| `/umami test` | Send a test event to Umami | `umami.admin` |

### Examples

```bash
/umami status        # Check plugin status
/umami test          # Send test event
/umami online        # List online players
/umami reload        # Reload config
```

## Permissions

- `umami.use` - Basic command usage (default: true)
- `umami.admin` - Admin commands (default: op)

## Umami Dashboard Integration

### Custom Events

The plugin sends custom events to Umami with the following structure:

```json
{
  "type": "event",
  "payload": {
    "website": "your-website-id",
    "name": "minecraft_player_login",
    "title": "Minecraft Server",
    "url": "/game",
    "language": "en-US",
    "data": {
      "player_id": "3f1c0a9e5b7d4c2e8a6b1d0f9e8c7b6a",
      "first_join": false,
      "op": false
    }
  }
}
```

### Event Categories

- `minecraft_player_*` - Player activity events
- `minecraft_server_*` - Server performance events (future)
- `minecraft_world_*` - World-specific events (future)
- `minecraft_plugin_*` - Plugin-specific metrics

## Privacy & Security

### What leaves the server

Every event is one HTTPS `POST` to `umami.api.endpoint` with this body:

| Field | Value |
|---|---|
| `website` | `umami.api.website_id` |
| `name` | Event name, e.g. `minecraft_player_login` |
| `title` | `umami.api.page_title` (default `Minecraft Server`) |
| `url` | `/game` |
| `language` | `en-US` |
| `data` | The event fields below |

Headers: `Authorization: Bearer <api_key>` when set, and `X-Forwarded-For: <player IP>` only
when `privacy.forward_ip: true`.

Every player event carries `player_id`: an HMAC-SHA256 pseudonym by default, or the raw UUID
when `privacy.anonymize_players: false`. `player_name` is added only with
`privacy.include_player_names: true`.

| Event | Fields | Only with `include_player_names: true` |
|---|---|---|
| `minecraft_server_startup` / `_shutdown`, `minecraft_plugin_reload` | none | |
| `minecraft_plugin_test` | `test`, `timestamp` | |
| `minecraft_player_login` | `first_join`, `op` | `player_name` |
| `minecraft_player_logout` | `session_time` (s), `op` | `player_name` |
| `minecraft_player_chat` | `message_length`, `recipients` (never the text) | `player_name` |
| `minecraft_player_craft` | `item`, `amount` | `player_name` |
| `minecraft_player_pickup` | `item`, `amount` | `player_name` |
| `minecraft_player_death` | `death_type`, `keep_inventory`, `exp_dropped` | `player_name`, `death_message`, `killer` |
| `minecraft_player_kill` | `victim_type`, `kill_type`, `exp_dropped` | `player_name`, `victim_name` |

### Data Anonymization

- **Player ids**: HMAC-SHA256 of the UUID keyed with a random 32-byte salt created on first run
  in `plugins/Umami/privacy-salt.key` (owner-only permissions). Keep the file private; keep it
  across restarts so ids stay stable; delete it to rotate every id.
- **IP addresses**: not forwarded unless `privacy.forward_ip: true`.
- **Names and death messages**: not sent unless `privacy.include_player_names: true`.
- **Chat**: only the message length and recipient count, never the text.

### Transport security

- The endpoint must be `https://`. Plain `http://` is accepted only for `localhost` or literal
  loopback/private-LAN IPs (127.0.0.0/8, ::1, 10/8, 172.16/12, 192.168/16), with a warning.
  Anything else keeps analytics off.
- Certificates and hostnames are always verified. The old `ignore_ssl_certificates` option was
  removed; if it is still set, startup logs a warning and ignores it.
- Redirects are not followed, so the API key can't be bounced to another host.

## Docker Support

Compatible with the [Legendary Minecraft Geyser Docker container](https://github.com/TheRemote/Legendary-Java-Minecraft-Geyser-Floodgate):

```yaml
services:
  minecraft:
    image: 05jchambers/legendary-minecraft-geyser-floodgate:latest
    ports:
      - "25565:25565"
      - "19132:19132"
    volumes:
      - ./umami-1.0.1.jar:/minecraft/plugins/umami.jar
```

## Error Handling

- **Never blocks the server**: one daemon sender thread with a bounded queue
  (`api.queue_capacity`, default 500). When it is full, new events are dropped and counted
  (`/umami status`).
- **Bounded retries**: only HTTP 429, 5xx and network errors are retried, up to
  `api.retry_attempts` total, with exponential backoff from `api.retry_delay` capped at 30 s.
- **Dead endpoint**: when retries run out, sending pauses for 30 s, doubling up to 15 min, and
  resumes on the next success. Warnings are rate-limited to one a minute.
- **Wrong key or URL**: HTTP 401, 403, 404 or a redirect halts sending until `/umami reload`,
  with one log line.
- **Startup**: a disabled, unconfigured or rejected endpoint never fails Paper startup; the
  plugin just stays dormant.

## Technical Details

### Architecture

- **Event-driven**: Minimal performance impact using Bukkit event system
- **Asynchronous**: All network operations run on separate threads
- **Modular**: Clean separation between tracking, queuing, and API communication

### Dependencies

- **Paper API**: 26.1.2+ for server integration
- **OkHttp**: HTTP client for Umami API communication
- **Gson**: JSON processing for event data

### Compatibility

- **Paper**: 26.1.2+ (recommended)
- **Java**: 21+
- **Geyser/Floodgate**: Compatible

## Troubleshooting

### Common Issues

**Plugin not tracking events:**

- Check if Umami configuration is correct
- Verify API endpoint is accessible
- Check server logs for error messages
- Use `/umami test` to verify connectivity

**High memory usage:**

- Reduce event queue size in configuration
- Check for network connectivity issues causing queue backup
- Monitor queue statistics with `/umami status`

**Performance issues:**

- Disable unnecessary event types
- Increase API timeout settings
- Check network latency to Umami instance

### Debug Mode

Enable debug logging in config.yml:

```yaml
debug: true
umami:
  debug:
    enabled: true
    log_api_calls: true
    log_events: true
```

## Contributing

Please review [Contributing Guidelines](./CONTRIBUTING.md) for developer documentation. Including;

- Development environment setup
- Code standards and testing procedures
- Pull request process
- Server management and Docker support
- Troubleshooting

### Developer Quick Start

```bash
# Set up development environment
make setup

# Quick development cycle
make dev

# Run tests
make test

# Test in Docker
make docker-test
```

## 🎓 Learn AI Powered Plugin Development

**Want to build your own Minecraft plugins?** I built our plugin collection using generative AI, and I can teach you how to do the same!

### What You'll Learn

- **AI Assisted Coding**: How to effectively use AI tools like GitHub Copilot, ChatGPT, and Claude for plugin development
- **Plugin Architecture**: Best practices for structuring robust, maintainable Minecraft plugins
- **Modern Development**: Paper API, Maven build systems, Docker testing, and CI/CD workflows
- **Problem Solving**: How to break down complex features into manageable tasks
- **Code Quality**: Testing, debugging, and optimizing AI generated code

### Course Topics

- **Getting Started**: Setting up your AI development environment
- **Plugin Fundamentals**: Events, commands, configuration, and permissions
- **Advanced Features**: Custom items, recipes, data persistence, and performance optimization
- **Testing & Deployment**: Docker containers, server management, and release workflows
- **Real Projects**: Build actual plugins from concept to completion

### Booking Information

#### 1-on-1 Coaching Sessions Available

- **Duration**: 1-2 hour sessions
- **Format**: Screen share coding sessions via video call
- **Family Friendly**: Parents are welcome and encouraged to join sessions, especially for younger students and curious parents wanting to learn alongside their children.

#### What's Included

- ✅ Live coding demonstration
- ✅ AI prompt engineering techniques
- ✅ Complete project setup and tooling
- ✅ Plugin publishing and distribution
- ✅ Follow up support and code review

### Get Started

Ready to accelerate your development with AI?

- **[Schedule your call](https://cal.com/carmelosantana/learn-minecraft-with-ai)** - Book a session today!
- **[Discord](https://discord.gg/udbJu8Sbyj)** - Ask questions, see examples.
- **Public SMP Server** - Join us at `play.xpfarm.org` and test our plugins live!

*Turn your plugin ideas into reality in hours, not weeks!*

## License

This project is licensed under the [GNU Affero General Public License v3.0 or later](LICENSE).
