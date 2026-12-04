# ChatModeration Plugin

A professional chat moderation plugin for Paper/Spigot 1.21.11, developed for Maghreb SMP.

## Features

### Chat Moderation
- **Spam Detection** - Configurable message rate limiting with customizable actions (warn, mute, kick)
- **Repeated Message Prevention** - Blocks identical messages sent multiple times
- **Chat Cooldown** - Per-player configurable cooldown between messages
- **Blocked Words Filter** - Case-insensitive word filtering with replace/block/mute actions
- **Staff Bypass** - Permission-based bypass for all restrictions

### Mute System
- **Temporary Mutes** - Duration support: seconds (s), minutes (m), hours (h), days (d)
- **Permanent Mutes** - Indefinite mutes with "permanent" keyword
- **Custom Reasons** - Required reason for all mutes
- **Automatic Expiration** - Mutes automatically expire and notify players
- **Manual Unmute** - Staff can remove mutes at any time
- **Mute Information** - Detailed mute status lookup command
- **Persistent Storage** - Mutes survive server restarts using JSON file storage
- **Staff Notifications** - Configurable notifications for mute/unmute actions

### Global Chat Management
- **Chat Clear** - Visual chat clearing with configurable line count
- **Global Chat Toggle** - Enable/disable global chat with broadcast notifications
- **Staff Bypass** - Authorized staff can chat when global chat is disabled

### Configuration
- **config.yml** - All plugin settings and thresholds
- **messages.yml** - Fully customizable messages with color codes and placeholders

## Installation

1. Download the latest `ChatModeration-1.0.0.jar` from the releases
2. Place the JAR in your server's `plugins/` folder
3. Start/restart your Paper/Spigot 1.21.11 server
4. Configure `plugins/ChatModeration/config.yml` and `messages.yml` as needed
5. Run `/chat reload` or restart the server to apply changes

## Commands

| Command | Description | Permission |
|---------|-------------|------------|
| `/mute <player> <duration> <reason>` | Mute a player | `chatmoderation.mute` |
| `/unmute <player>` | Unmute a player | `chatmoderation.unmute` |
| `/mutecheck <player>` | Check mute status | `chatmoderation.check` |
| `/clearchat` | Clear global chat | `chatmoderation.clear` |
| `/chat toggle` | Toggle global chat | `chatmoderation.toggle` |
| `/chat reload` | Reload configuration | `chatmoderation.admin` |

### Duration Formats
- `10s` - 10 seconds
- `5m` - 5 minutes
- `2h` - 2 hours
- `7d` - 7 days
- `permanent` - Permanent mute

### Aliases
- `/mute` → `/tempmute`
- `/mutecheck` → `/muteinfo`
- `/clearchat` → `/cc`

## Permissions

| Permission | Description | Default |
|------------|-------------|---------|
| `chatmoderation.mute` | Mute players | OP |
| `chatmoderation.unmute` | Unmute players | OP |
| `chatmoderation.check` | View mute information | OP |
| `chatmoderation.clear` | Clear global chat | OP |
| `chatmoderation.toggle` | Toggle global chat | OP |
| `chatmoderation.bypass` | Bypass all chat restrictions | OP |
| `chatmoderation.admin` | Full admin access (includes reload) | OP |

## Configuration

### config.yml
```yaml
chat-cooldown:
  enabled: true
  cooldown-seconds: 3
  bypass-permission: "chatmoderation.bypass"

spam-detection:
  enabled: true
  max-messages: 5
  time-window-seconds: 10
  action: "MUTE"  # WARN, MUTE, KICK
  mute-duration: "5m"
  bypass-permission: "chatmoderation.bypass"

repeated-message:
  enabled: true
  max-repeats: 3
  bypass-permission: "chatmoderation.bypass"

blocked-words:
  enabled: true
  words:
    - "badword1"
    - "badword2"
  replacement-character: "*"
  action: "REPLACE"  # REPLACE, BLOCK, MUTE
  mute-duration: "10m"
  bypass-permission: "chatmoderation.bypass"

mute-system:
  default-reason: "No reason provided"
  time-format: "dd/MM/yyyy HH:mm"
  notify-staff-on-mute: true
  notify-staff-on-unmute: true
  staff-notification-permission: "chatmoderation.admin"

global-chat:
  enabled: true
  disabled-message: "&cGlobal chat is currently disabled."
  enabled-message: "&aGlobal chat has been enabled."
  bypass-permission: "chatmoderation.bypass"

chat-clear:
  lines: 100
  clear-message: "&eChat has been cleared by &6%staff%&e."
  see-clear-message-permission: "chatmoderation.clear"

storage:
  type: "FILE"
  file:
    filename: "mutes.json"
```

### messages.yml
All messages support `&` color codes and placeholders:
- `%player%` - Target player name
- `%staff%` - Staff member name
- `%duration%` - Mute duration
- `%reason%` - Mute reason
- `%expiration%` - Formatted expiration date
- `%remaining%` - Time remaining
- `%seconds%` - Cooldown seconds
- `%version%` - Plugin version
- `%message%` - Original message content

## Data Storage

Mutes are stored in `plugins/ChatModeration/mutes.json` with the following structure:

```json
[
  {
    "playerId": "uuid-string",
    "playerName": "PlayerName",
    "staffId": "uuid-string",
    "staffName": "StaffName",
    "reason": "Spam",
    "muteTime": 1699999999999,
    "expirationTime": 1700000000000,
    "permanent": false
  }
]
```

- Uses UUIDs for reliable player identification
- Atomic file writes with backup for corruption prevention
- Automatic cleanup of expired mutes on startup
- Asynchronous I/O to prevent main thread blocking

## Building from Source

### Requirements
- Java 21+
- Maven 3.8+

### Build Steps
```bash
git clone <repository-url>
cd chat-moderation-plugin
mvn clean package
```

The compiled JAR will be in `target/ChatModeration-1.0.0.jar`

## Testing

### Automated Tests
Run unit tests with:
```bash
mvn test
```

### Manual Testing Checklist
- [ ] Normal chat works without restrictions
- [ ] Chat cooldown prevents rapid messages
- [ ] Spam detection triggers after threshold
- [ ] Repeated identical messages are blocked
- [ ] Blocked words are filtered/replaced/mute
- [ ] Temporary mute works with various durations
- [ ] Permanent mute works
- [ ] Expired mutes automatically end
- [ ] Manual unmute works
- [ ] Mute info displays correctly
- [ ] Mutes persist after server restart
- [ ] Chat clear works visually
- [ ] Global chat toggle works with notifications
- [ ] Staff bypass works for all restrictions
- [ ] All permissions enforced correctly
- [ ] Configuration reload works
- [ ] Tab completion works for all commands
- [ ] Multiple players handled correctly

## Performance

- **Thread-safe** - All managers use concurrent collections
- **Async operations** - File I/O and cleanup run asynchronously
- **Efficient tracking** - Message history cleaned automatically
- **Minimal overhead** - No unnecessary scheduled tasks
- **Memory conscious** - Player data cleaned on disconnect

## Compatibility

- **Paper 1.21.11** - Primary target
- **Spigot 1.21.11** - Compatible (uses only shared APIs)
- **Java 21** - Required

## Support

For issues, feature requests, or contributions, please visit the Maghreb SMP repository.

## License

This project is licensed under the MIT License - see the LICENSE file for details.

## Credits

Developed for **Maghreb SMP** Developer Test.# smp-chat-moderation-commands-spam-detect-
