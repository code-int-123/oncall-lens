# Slack and Microsoft Teams incident bot

The incident bot is off by default. When `bot.enabled` is true, a webhook investigation or a manual notify can create or reuse an incident channel and post progress plus the report draft.

Writes stay behind the existing rules:

- `writesEnabled` must be true before the bot creates a channel or posts.
- When approvals are required, the bot returns a dry-run preview instead of posting.
- `bot.createChannels` and `bot.postUpdates` turn channel creation and status posts on or off.

Follow-up questions in the incident thread call read-only tools only: knowledge-base search, incident correlation, and root-cause ranking. They do not acknowledge alerts, comment on tickets, or publish reports. Posting the answer back into Slack or Teams is a write. It requires `writesEnabled` and, when approvals are on, a preview. `POST /bot/slack` answers Slack URL verification by echoing `challenge`.

## Endpoints

HTTP mode, when the bot is enabled:

- `POST /bot/notify` starts or updates the incident channel.
- `POST /bot/followup`, `POST /bot/slack`, and `POST /bot/teams` answer a follow-up question. Slack event payloads may send the question in `event.text`.

MCP:

- `bot_follow_up` is read-only.
- `notify_incident_channel` is a write tool and appears only when writes are enabled.

## Configuration

```yaml
writesEnabled: true
bot:
  enabled: true
  createChannels: true
  postUpdates: true
  slackApiBase: https://slack.com
  teamsApiBase: https://graph.microsoft.com/v1.0
  teamsTeamId: lumen-ops
slack:
  botToken: ""
```

Point `bot.slackApiBase` and `bot.teamsApiBase` at a stub server in tests. The Slack calls are `conversations.create` and `chat.postMessage`. The Teams calls create a channel and post a message under `/teams/{teamId}/channels`.

A resolved webhook posts a status update when `bot.postUpdates` is true.
