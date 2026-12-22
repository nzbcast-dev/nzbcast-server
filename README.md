# NzbCast server

Core library behind NzbCast. It searches Newznab indexers, races candidate Usenet releases, probes tracks with
`ffprobe`, and streams video over HTTP byte ranges with nothing downloaded to disk.

There is no user-facing media frontend in this repo. A frontend app depends on `nzbcast:server`, starts it with
`runNzbcast`, and mounts whatever routes its players expect:

```kotlin
fun main() = runNzbcast { core -> myRoutes(core) }
```

Two Gradle modules live here:

- `server`: Ktor CIO server on port `8700`. Handles TMDB metadata (plus optional OMDb ratings), Newznab search and
  ranking, playback and release racing via [usenet-kotlin](https://github.com/carterhudson/usenet-kotlin), SQLite
  progress and My List storage, `/settings`, and `/logs`.
- `api`: shared models (`nzbcast.shared`) and `NzbCore`, the interface frontends call into.

If you just want to run NzbCast, install a frontend instead. Right now that's
[nzbcast-jellyfin](https://github.com/nzbcast-dev/nzbcast-jellyfin), which puts Jellyfin's API in front of this server
for apps like Swiftfin and Findroid.

## Requirements

- A Usenet provider and at least one Newznab indexer (API URL and key); extra indexers and Usenet block accounts are
  optional
- A TMDB API read access token (an OMDb API key is optional for Rotten Tomatoes scores)
- JDK 17+ and `ffprobe` (`ffmpeg`) on `PATH`

## Building and testing

Frontends (such as `nzbcast-jellyfin`) are checked out beside this repo and include it as a Gradle composite build.
A `../usenet-kotlin` checkout beside this repo overrides the published Maven Central version when present.

```bash
./gradlew :server:test
```

## Keep it on your home network

Until you set a password at `/settings`, every other route refuses requests. After that, `/settings`, `/logs`, and
connected frontends all require that password (with any username). If you forget it, delete `NZBCAST_PASSWORD` from
`server.env` and restart the server.

Don't port-forward this to the internet. NzbCast speaks plain HTTP, so your password crosses the network unencrypted.
For access away from home, use a VPN like Tailscale or WireGuard; `tailscale serve` or a reverse proxy like Caddy also
gives you HTTPS.

To block DNS rebinding, the server returns `403` for any `Host` header other than an IP address, `localhost`, or the
machine's hostname (with or without `.local`). Add any extra names you use (such as a Tailscale or reverse proxy
hostname) to `NZBCAST_HOSTNAMES`.

## Configuration and data

| Environment | Config (`server.env`) | Data (`library.db`, `server.log`, `secret.key`) |
|---|---|---|
| Linux / macOS | `~/.config/nzbcast/server.env` (or `$XDG_CONFIG_HOME/nzbcast/`) | `~/.local/share/nzbcast/` (or `$XDG_DATA_HOME/nzbcast/`) |
| Windows | `%APPDATA%\nzbcast\server.env` | `%LOCALAPPDATA%\nzbcast\` |
| System install / Docker | `/etc/nzbcast/server.env` or `/config/server.env` | `/var/lib/nzbcast/` or `/data/` |

Set `NZBCAST_CONFIG_DIR` or `NZBCAST_DATA_DIR` in the process environment to override those directories.

The `/settings` page writes `server.env` and reloads the server in place. You can also edit `server.env` by hand: one
`KEY=value` per line, no quotes. Process environment variables win over the file.

```bash
TMDB_READ_TOKEN=...
NEWZNAB_URL=https://indexer.example/api
NEWZNAB_API_KEY=...
NEWZNAB_NAME=Main             # optional label (also _ENABLED [default true], _TIMEOUT [default 15s])
NEWZNAB_2_URL=...             # optional extra indexer (also _API_KEY, _NAME, _ENABLED, _TIMEOUT; add _3, _4, ...)
USENET_HOST=news.example.com
USENET_PORT=563               # optional, default 563
USENET_TLS=true               # optional, defaults to true on every port except 119
USENET_USER=...
USENET_PASS=...
USENET_CONNECTIONS=20         # optional, default 20
USENET_BLOCK_1_HOST=...       # optional block account for missing articles (also _PORT, _TLS, _USER, _PASS,
                              # _CONNECTIONS [default 10], _ENABLED [default true]; add _2, _3, ... for more)
OMDB_API_KEY=...              # optional, Rotten Tomatoes scores
NZBCAST_PASSWORD=...          # set on first run via /settings
NZBCAST_LANGUAGE=en           # optional, audio language (omit for each title's original language)
NZBCAST_SUBTITLE_LANGUAGE=en  # optional, subtitle language (defaults to NZBCAST_LANGUAGE, or en)
NZBCAST_SUBTITLES=always      # optional, show subtitles even when audio matches your language
NZBCAST_MAX_QUALITY=1080p     # optional, max resolution to prefer: 2160p, 1080p (default), or 720p
NZBCAST_REGION=US             # optional, country whose streaming services decide what is trending (default US)
NZBCAST_TRENDING_SOURCES=netflix,hulu # optional, services trending draws from: netflix, hulu, hbo, prime, disney,
                              # paramount, apple, peacock, and rent (movies to rent or buy); default all
NZBCAST_PREWARM_NEXT_EPISODE=true # optional, pre-warm next episode search near end of playback (default true)
NZBCAST_HOSTNAMES=...         # optional, extra allowed Host headers (comma- or space-separated)
```

`library.db` stores watch progress, My List, and failed releases. `secret.key` signs client auth tokens; delete it to
sign every app out.

## Documentation

[AGENTS.md](AGENTS.md) maps the codebase.

## Disclaimer

NzbCast doesn't host, index, or provide any content. It searches the indexers you configure and streams from the Usenet
provider you pay for. Follow the laws where you live.

## AI disclosure

AI coding assistants were used on parts of this project, including code, tests, and documentation. All changes were
directed and reviewed by me.

## License

Apache License 2.0. See [LICENSE](LICENSE).
