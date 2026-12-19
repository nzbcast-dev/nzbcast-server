# NzbCast server

Streams movies and TV from Usenet without downloading them first. This repo is the server, as a library: it finds
releases and streams them. It has no frontend of its own. A frontend is its own app that depends on the server and
runs it, adding the routes its players talk to.

- **Server** (`server`): a Ktor server on port 8700. It searches your Newznab indexers, ranks the releases and streams
  the best one from your Usenet provider. It tries several releases at once and moves on when one is dead. Titles,
  artwork and recommendations come from TMDB (The Movie Database). It also serves a settings page at `/settings`.
- **API** (`api`): what a frontend builds against: the data the server sends, and `NzbCore`, what the server does
  for a frontend.

A frontend's `main` is one call:

```kotlin
fun main() = runNzbcast { core -> myRoutes(core) }
```

To install NzbCast, install a frontend. The first is
[nzbcast-jellyfin](https://github.com/nzbcast-dev/nzbcast-jellyfin), Jellyfin's API for Jellyfin apps (Swiftfin and
Findroid, today). Frontends are checked out beside this repo and take the server from this checkout. Streaming from
Usenet is the [usenet-kotlin](https://github.com/carterhudson/usenet-kotlin) library.

## Requirements

- A Usenet provider and a Newznab indexer (an API URL and key). More indexers, and block accounts on other
  providers, are optional.
- A TMDB API read access token. An OMDb (Open Movie Database) key is optional and adds Rotten Tomatoes scores.
- To build it: JDK 17 or newer.

## Settings

The settings page writes `/etc/nzbcast/server.env` (`~/.config/nzbcast/server.env` when the server runs as a user),
and the server reads it when it starts. You can also edit it by hand, one `NAME=value` per line, with the value as is
and no quotes. Environment variables of the same names win over the file.

```bash
TMDB_READ_TOKEN=...
NEWZNAB_URL=https://indexer.example/api
NEWZNAB_API_KEY=...
NEWZNAB_2_URL=...          # optional, more indexers searched together with the first; also _API_KEY.
                           # Number more of them _3, _4 and so on.
USENET_HOST=news.example.com
USENET_PORT=563            # optional, default 563
USENET_USER=...
USENET_PASS=...
USENET_CONNECTIONS=20      # optional, default 20
USENET_BLOCK_1_HOST=...    # optional block account, asked for articles the provider is missing; also _PORT,
                           # _USER, _PASS and _CONNECTIONS. Number more of them _2, _3 and so on.
OMDB_API_KEY=...           # optional
NZBCAST_PASSWORD=...       # set on first run; apps, the settings page and the logs ask for it
NZBCAST_LANGUAGE=en        # optional, audio language; leave it out for each title's original language
NZBCAST_SUBTITLE_LANGUAGE=en  # optional, subtitle language, default English
NZBCAST_SUBTITLES=always   # optional; leave it out to show subtitles only when the audio is in another language
NZBCAST_HOSTNAMES=...      # optional, more names the server answers to, comma-separated (see below)
```

Watch progress, My List and failed releases are stored in `/var/lib/nzbcast/library.db`
(`~/.local/share/nzbcast/library.db` when the server runs as a user). Beside it are the logs (`server.log`) and
`secret.key`, which signs the tokens apps get when they sign in. Deleting it signs every app out.

## Keep it at home

NzbCast asks for a password before anything else. On first run the settings page has only a password form, and
nothing else works until it is set: not the other settings, not the logs, and no app can sign in. After that the
settings page and the logs ask for it, with any user name, and so do frontends like NzbCast for Jellyfin when they
sign in. Forgot it? Delete `NZBCAST_PASSWORD` from server.env and restart the server to set a new one.

Even with a password, keep it on your home network and don't forward its port to the internet. It speaks plain HTTP,
so that password crosses the network unencrypted. If you want it away from home, put it behind a VPN like Tailscale
or WireGuard. `tailscale serve`, or a reverse proxy like Caddy, gets you HTTPS as well.

The server answers only to its IP addresses, `localhost`, and the machine's name with and without `.local`, so a web
page can't reach it under a name of its own. To use another name, like a Tailscale or reverse proxy name, list it in
`NZBCAST_HOSTNAMES`.

## Disclaimer

NzbCast doesn't host, index, or provide any content. It searches the indexers you set up and streams from the Usenet
provider you pay for. What you stream is on you, so follow the laws where you live.

## Documentation

[AGENTS.md](AGENTS.md) maps the code.

## AI disclosure

Anthropic's Claude was used for various tasks on this project, including writing and reviewing code, tests and
documentation. All changes were directed and reviewed by the author.
