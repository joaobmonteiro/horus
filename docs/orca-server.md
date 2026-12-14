# Orca Server on your phone

Horus can run [Orca Server](https://github.com/stablyai/orca), the headless
runtime that Orca Desktop and Orca Mobile pair with, inside its Debian
workspace. Your phone becomes a small coding server: you drive agents,
terminals and git worktrees on it from a laptop or another phone, and the
work keeps going when the laptop is closed.

No root, no VPS, no computer required. Remote access goes over
[Tailscale](https://tailscale.com), so nothing is opened to the internet.

> Status: new and experimental. The server has been tested under PRoot in a
> lab (x86_64), not yet on a phone. See [What is verified](#what-is-verified)
> before you rely on it.

> **Agents started from Orca don't ask before acting.** Orca launches Claude
> Code with `--dangerously-skip-permissions` and Codex with
> `--dangerously-bypass-approvals-and-sandbox` by default. On the phone that
> means any command as your Linux user, `sudo` included. See
> [Agents](#agents-and-sign-in) for how to turn the prompts back on.

## How it fits together

```
Orca Desktop (laptop)          Orca Mobile (another phone)
        │                               │
        └──────── Tailscale (your tailnet only) ────────┐
                                                        ▼
Android phone
  ├─ Tailscale app (Android VPN, gives the phone a 100.x.y.z address)
  └─ Horus
       └─ foreground service, own process, CPU wake lock
            └─ PRoot ── Debian 13, your Linux user
                 └─ horus-orca serve ── orca-ide serve, port 6768, bound to 100.x.y.z
                      ├─ terminals (node-pty)
                      ├─ claude, codex, opencode (each with the login from its Horus tile)
                      └─ /workspace/projects/<repo> and its git worktrees
```

The agents do their thinking in the cloud (Anthropic, OpenAI, or whichever
provider OpenCode uses). The phone runs the agent CLIs, git, your builds and
your tests.

## Requirements

- An ARM64 phone with Horus and **a Debian user**. Orca ships glibc builds
  only, so Alpine (musl) can't run it.
- About **400 MB free** for the install (70 MB download, about 180 MB
  unpacked, and room for the previous build during an update), plus whatever
  your repos and toolchains need. Aim for a few GB free.
- **6 GB of RAM or more** is the realistic minimum. The idle server alone used
  about 620 MB in the lab.
- **A charger.** The idle server keeps about a third of a CPU core busy under
  PRoot (see [Memory and performance](#memory-and-performance)), so plan to
  keep the phone plugged in while it runs.
- **Tailscale** on Android (needs Android 8.0+) and on every device you'll
  connect from, all signed in to the same tailnet.
- **Orca Desktop** and/or **Orca Mobile** on the devices you'll connect from.
- Accounts for the agents you use (Claude, ChatGPT/OpenAI, and so on).
- Optional: a computer with `adb` for [`horus tune`](#lift-androids-process-limit-horus-tune)
  and for USB-only use.

## Set up

### 1. Get a Debian user

If you picked Debian at setup, skip this. Otherwise the Orca Server tile says
**Needs a Debian user**. Tap your user card at the top of the home screen,
then **Add a Debian user → ADD**. Your Alpine user stays. To use Debian, tap it
under **OTHER USERS** and confirm; switching stops every running app and
shell.

### 2. Sign in to your agents in Horus first

Open **Claude Code**, **Codex** and **OpenCode** from their tiles once each
and sign in there. Orca uses those same logins (see [Agents](#agents-and-sign-in)).
Then exit them, so they don't take up session slots or memory.

### 3. Open the Orca Server tile

The first open:

1. installs base packages with apt (zsh, git, curl, jq, ripgrep, python3,
   procps, bash, openssh-client);
2. downloads the latest Orca Server release for arm64, checks its SHA-256
   against the `orca-server-sha256sums.txt` published in the same release, and
   only then unpacks it to `/opt/horus/orca-server/<version>`;
3. runs the new build's `--version` and refuses to use it if that fails;
4. links `orca-ide` and `orca` into `/usr/local/bin` and starts the server.

In the lab, unpacking and the checks took about 45 seconds on top of the
70 MB download, and the first start took about 2 minutes to reach `Orca
server ready` (later starts 65–80 seconds; the same server starts in 10–12
seconds without PRoot). Those are x86 lab numbers; expect a phone to be
slower. The output looks roughly like this (trimmed):

```
Downloading Orca Server v1.4.309 (arm64)…
Checksum OK: 3f1c…  orca-server-linux-arm64.tar.gz
Unpacking Orca Server…
Orca Server v1.4.309 is installed (orca …).
Orca Server v1.4.309 on Horus
  Reachable from: your tailnet (Tailscale) at 100.x.y.z (port 6768)
  Orca Desktop: Settings → Remote Orca Servers → Add Server, paste the pairing URL below.
  Orca Mobile:  open a Bare terminal and run: horus-orca pair --mobile
  Treat pairing links like passwords. Ctrl+C stops the server.
  Starting takes a minute or two on a phone.

Orca server ready
…
Pairing URL: orca://pair?code=…
```

Orca also prints the bound and advertised endpoints and a PTY self-test line;
the self-test should pass. Without Tailscale connected, the "Reachable from"
line says **this phone only** and explains the options.

The session is a normal Horus session: it has a notification and keeps
running with the screen off. It counts toward **Settings → Sessions → Apps at
once** (default 2), but the agents Orca starts inside it don't.

**Stopping it.** Ctrl+C shuts the server down cleanly in a few seconds when no
Orca terminals are open. If Orca terminals are open, Orca keeps its terminal
daemon and their shells alive on purpose, so the Horus session may keep
running after Ctrl+C, and the next start reattaches to them. To stop
everything, tap **TERMINATE** next to Orca Server under **ACTIVE SESSIONS** on
the Horus home screen.

## Connect

### Tailscale on Android

Install Tailscale on Android itself, not inside Debian.

1. Install **Tailscale** from Google Play or Tailscale's download page.
2. Open it, tap **Get Started**, accept the VPN prompt and sign in.
3. Install Tailscale on your laptop (and on the phone that will run Orca
   Mobile) and sign in to the same tailnet.
4. Make it reconnect on its own: Android **Settings → Network & internet →
   VPN** (Samsung: **Settings → Connections → More connection settings →
   VPN**), tap the gear next to Tailscale and turn on **Always-on VPN**. Leave
   **Block connections without VPN** off unless you want the phone offline
   whenever Tailscale is down.
5. Give Tailscale unrestricted battery too (see [Battery](#battery)).

Android runs one VPN at a time; turning on another VPN app disconnects
Tailscale.

Horus picks the address **when the session starts**. If you connect or
disconnect Tailscale later, stop the Orca Server session and open the tile
again. Only the tile passes Android's network addresses in: `horus-orca serve`
typed in a terminal can't know them, so it stays on this phone (loopback) and
says so.

When Tailscale is connected, the server listens **only** on the phone's
Tailscale address. Nothing listens on Wi-Fi, and devices outside your tailnet
can't reach it.

### Pair Orca Desktop

1. Copy the `Pairing URL` from the session: the **COPY** key opens the screen
   as selectable text. Send it to your laptop over something private, or
   retype it.
2. In Orca Desktop: **Settings → Remote Orca Servers → Add server**, paste it
   into **Access link**, give it a name, and click **Add server**.
3. If it shows **Disconnected**, click **Connect**.

Each start of the server prints a new link and retires the unused one from
the previous start. Already-paired clients keep working. For a fresh link
without restarting, open a **Bare terminal** and run:

```sh
horus-orca pair
```

The Bare terminal is a separate PRoot process; it reaches the server through
the server's Unix socket. That worked in the lab, but socket paths are limited
to about 108 bytes on the host, and on Android Horus's paths are expected to
be 94–100, so it should fit with little room to spare. If `horus-orca pair`
can't find the server on your phone, run it in a terminal opened from Orca
Desktop instead, or restart the server for a new link.

### Pair Orca Mobile

In a Bare terminal:

```sh
horus-orca pair --mobile
```

It prints a QR code and a link. In Orca Mobile, choose **Pair** and scan the
code, or paste the link. If the QR code is too wide for the screen, turn the
phone sideways or use the link. The phone running Orca Mobile must be in your
tailnet too: mobile pairing works only on the same network or tailnet unless
you use Orca Relay (`horus-orca pair --mobile --relay`, which needs
`orca-ide auth login`; untested on Horus).

If the Bare terminal can't reach the server, put
`ORCA_SERVE_ARGS=--mobile-pairing` in `~/.config/horus/orca.env` and reopen
the tile: the session then prints the mobile QR code at start instead of the
Desktop link.

### Without Tailscale: USB only

With Tailscale off, the server listens on the phone's loopback only. From a
computer with USB debugging allowed:

```sh
adb forward tcp:6768 tcp:6768
# or, if you use the horus CLI and have paired: horus forward 6768
```

Then add the server in Orca Desktop with the pairing URL the session printed;
it points at `127.0.0.1`. `horus-orca pair` does the same for a fresh link and
reminds you of the `adb forward` command. The forward lasts until the cable
comes out. Orca Mobile can't pair this way.

### Whole-Wi-Fi access (opt-in)

To let every device on the same Wi-Fi reach the server, put
`ORCA_EXPOSE=lan` in `~/.config/horus/orca.env` and reopen the tile. The
server then binds the phone's Wi-Fi address (not mobile data). Pairing is
still required, but anyone on that network can reach the port. Prefer
Tailscale.

Android doesn't let Linux programs list the phone's network interfaces, so
Horus passes the addresses to Orca through a small Node preload
(`/usr/local/lib/horus/horus-net-shim.cjs`). Tailscale and private-LAN clients
are accepted without it; it only matters for clients with public addresses on
the phone's own network, such as global IPv6 on the same Wi-Fi.

## Agents and sign-in

In Horus, Claude Code, Codex and OpenCode each run as their own Linux user
with their own home and login. Orca runs as **your** user, so Horus bridges
the two:

- `claude`, `codex` and `opencode` on your PATH are Horus commands that run
  the app's install in that agent's home. When Orca starts an agent, it uses
  the login you made in the agent's tile. An agent you never opened in the app
  is installed on first use.
- `horus-orca serve` links `~/.claude`, `~/.claude.json`, `~/.codex`,
  `~/.config/opencode` and `~/.local/share/opencode` to the agents' homes so
  Orca sees the same settings and history. It only links a path you don't
  already have; if you made your own `~/.claude`, yours wins.
- It also links each agent home's `.orca/agent-hooks` back to your
  `~/.orca/agent-hooks`, so Orca's status hooks (working, waiting, done) still
  run when the agent runs in its own home. Checked in the lab with a stand-in
  for Claude Code; Codex is expected to work the same way but wasn't tested.

The reliable path: open each agent tile once, sign in, then use it from Orca.
If an agent says it's signed out in Orca, see
[Troubleshooting](#troubleshooting).

**Orca changes the agents' settings, in the app too.** Because of those
links, what Orca writes lands in the agent homes the Horus tiles use: hooks
and a status line in `.claude/settings.json` (Orca keeps a `.bak`), hooks in
`.codex/hooks.json`, and project trust entries in `.claude.json` and Codex's
`config.toml`. Claude Code and Codex opened from their Horus tiles see those
changes as well.

### Permission prompts are off by default

Orca launches agents with their permission-bypass flag: Claude Code with
`--dangerously-skip-permissions`, Codex with
`--dangerously-bypass-approvals-and-sandbox`, OpenCode and others with their
equivalent. Horus doesn't change that.

On the phone this means an agent started from Orca can run **any command as
your Linux user without asking**, including Horus's `sudo` (which has no
password), and can read and change everything in the workspace, every repo in
`/workspace/projects`, your git credentials and the agents' logins. PRoot is
not a sandbox, and Orca's own docs say a worktree is not one either. A prompt
injection in a repo, issue or web page the agent reads can act with all of
that.

To get the prompts back, Orca's docs describe **Settings → Agents → Agent
Permissions**: choose **Manual** instead of **Yolo**. You can also edit one
agent's launch arguments under **Settings → Agents**. These are Orca client
settings; check they apply to agents on the phone by looking at the running
command in a Bare terminal (`pgrep -af claude`, `pgrep -af codex`).

Put repos in `/workspace/projects`. Every Horus user and agent can read and
write there. Set up git credentials as your Debian user (`gh auth login`, or
an SSH key with `ssh-keygen`) so agents can push.

For compilers: `sudo apt install build-essential`. The base install leaves it
out to save space.

## Keeping it running

### What survives and what doesn't

Survives: screen off, switching apps, closing the Horus UI, Android killing
the UI. Sessions run in a foreground service in their own process, and Horus
holds a CPU wake lock while any session runs.

Does **not** survive:

- a phone reboot (including scheduled auto-restarts and system updates);
- Android killing Horus's session process (low memory, a vendor battery
  manager, or the process limit below);
- **Force stop** in Android's app settings, updating Horus, switching Linux
  user, or logging out;
- uninstalling Horus or clearing its storage, which also **deletes the Debian
  workspace, your repos and Orca's pairings**. Push your work.

Nothing in Horus starts at boot. There is no systemd under PRoot, so Orca's
`serve service install` can't work, and `tmux` doesn't help either: when
Android kills Horus, everything inside it dies, tmux included.

### Recovery after a reboot or a kill

1. Unlock the phone. Check Tailscale is connected (Always-on VPN reconnects it
   at boot).
2. Open Horus and sign in.
3. Horus keeps a list of the sessions that were running and starts them again,
   same command, fresh process, when its service comes back. Look under recent
   sessions on the home screen: if Orca Server is there, open it and check for
   `Orca server ready`. If not, tap the **Orca Server** tile. A lock left
   behind by the killed server is cleared automatically when it can't belong
   to a running server.
4. In Orca Desktop, click **Connect** if the server shows Disconnected.
   Pairings are kept in Orca's data in your home, so you don't need to pair
   again.

Terminals and agents that were running inside Orca were killed with it. Orca
may keep restored agent sessions asleep until you open them; `orca-ide serve
restore resume` wakes them all.

If the relaunched session shows the wrong address (for example, it started
before Tailscale connected), terminate it under **ACTIVE SESSIONS** and tap
the tile again.

### Battery

Give **both Horus and Tailscale** unrestricted battery. Otherwise Android may
pause them or cut their network with the screen off.

- Horus: **Settings → Background → Unrestricted battery → ALLOW** in Horus
  (setup asks for this too).
- Android: **Settings → Apps → Horus → Battery → Unrestricted**. Do the same
  for Tailscale.

Samsung One UI (menu names vary a little between versions):

- **Settings → Battery and device care → Battery → Background usage limits →
  Never sleeping apps**: add Horus and Tailscale. Make sure neither is under
  Sleeping or Deep sleeping apps.
- **Battery and device care → ⋮ → Automation**: turn off **Auto restart at
  set times**, or the phone reboots itself and the server stops.
- **Battery → More battery settings → Protect battery** (One UI 6.1 and
  later: **Battery protection**): turn it on. A phone that lives on a charger
  should stop at about 85%.

### Heat

Even idle, the server keeps the CPU busy (see
[Memory and performance](#memory-and-performance)), and a phone running
builds on a charger gets hot. Hot phones throttle. Take it
out of its case, keep it somewhere cool and out of the sun, and use a normal
charger rather than a fast one if you can. Over USB, `horus status` from the
CLI reports Android's thermal state.

### Lift Android's process limit (`horus tune`)

Android 12 and newer kill an app's background child processes beyond a small
limit shared by all apps (the "phantom process" limit). Everything in the
Debian guest counts: Orca, its terminals, agents, `git`, compilers. When it
hits, a session can end with signal 9 for no obvious reason.

The [`horus` CLI](../cli/README.md) lifts it from a computer with `adb` and
USB debugging allowed. No pairing is needed, only Horus installed:

```sh
npm install -g horus-cli
horus tune
```

It runs these over adb:

```sh
adb shell device_config set_sync_disabled_for_tests persistent
adb shell device_config put activity_manager max_phantom_processes 2147483647
# Android 14 and newer also:
adb shell settings put global settings_enable_monitor_phantom_procs false
```

On Android 11 or older it does nothing. The change is **system-wide** (every
app on the phone) and lasts across reboots until a factory reset. To undo it
fully:

```sh
adb shell device_config delete activity_manager max_phantom_processes
adb shell device_config set_sync_disabled_for_tests none
# Android 14 and newer:
adb shell settings put global settings_enable_monitor_phantom_procs true
```

This is the only step that needs a computer, and it's optional. Without it,
expect long builds or several agents at once to get killed now and then.

## Memory and performance

A phone isn't a laptop. Start small:

- **One agent at a time.** Add a second once you've watched memory with one.
- **Cloud inference only.** Don't run local models.
- **No Docker.** It needs kernel features PRoot can't provide.
- **Limit build parallelism**: `make -j2`, `CARGO_BUILD_JOBS=2`, and similar.
  Put `export MAKEFLAGS=-j2` in `~/.zshrc` if you build a lot.
- PRoot intercepts every system call, so file-heavy work (`npm install`,
  `git status` on a huge repo) is slower than on a laptop.
- Orca's per-terminal memory limits (`ORCA_TERMINAL_MEMORY_MAX`) need systemd
  and don't work here.

What the server costs, measured under PRoot on an x86 lab machine (a phone is
probably slower):

- Start to `Orca server ready`: 65–80 seconds, about 2 minutes the first time
  (10–12 seconds without PRoot).
- Idle memory: about 620 MB across 5 processes.
- Idle CPU: about 35% of one core. Orca's terminal host wakes about 40 times a
  second, and PRoot traces every wakeup. That is a real battery and heat cost
  for as long as the server runs, even with nothing happening: keep the phone
  on charge, and stop the server when you don't need it.

Watch memory:

- `free -m` in a Bare terminal. It shows the **whole phone's** memory; watch
  the `available` column.
- `orca-ide diagnostics memory` shows what Orca and its terminals use.
- The **RAM** figure on the Horus home screen is Android's estimate of memory
  **available on the whole phone** right now (`ActivityManager.MemoryInfo.availMem`):
  free memory plus cache Android can reclaim. It is not what Horus uses and
  not a limit on Horus. It refreshes every 8 seconds while the home screen is
  open. "About 2 GB" means the phone as a whole has roughly 2 GB to spare; it
  falls as Orca and agents use more. When it stays below a few hundred MB,
  Android starts killing things, and Horus can be one of them.

Samsung's **RAM Plus** (virtual memory on storage) can help a little under
pressure but is slow; it doesn't show up in the RAM figure.

## Updating and pinning a version

Orca publishes releases often. Horus installs the latest on first open and
then leaves it alone; the server doesn't update itself.

In a Bare terminal, a terminal opened from Orca, or over SSH (it uses Horus's
`sudo`):

```sh
horus-orca update             # latest release
horus-orca update v1.4.309    # a specific version: install, roll back, or pin
horus-orca update --force     # reinstall the current one
```

Every update gets the same checksum and `--version` checks as the first
install. The running server keeps using its build until you stop it and open
the tile again; tap **TERMINATE** under **ACTIVE SESSIONS** so Orca's
terminal daemon stops too (see [Stopping it](#3-open-the-orca-server-tile)). Horus keeps the current and previous builds in
`/opt/horus/orca-server` and deletes older ones.

To stay on a version, just don't run `horus-orca update`. Orca Desktop and
Mobile update often, so if one reports a problem with the server's version,
update the server.

## Settings (`~/.config/horus/orca.env`)

One `KEY=value` per line; `#` lines are comments, and unknown keys are
reported and ignored. The file is read, never run as a script. Changes apply
the next time the session starts.

| Key | Default | Meaning |
| :-- | :-- | :-- |
| `ORCA_EXPOSE` | `tailscale` if Tailscale is connected, else `local` | `tailscale`: bind the phone's Tailscale address only (fails if Tailscale is off). `local`: loopback only. `lan`: the phone's Wi-Fi address, so every device on that Wi-Fi (not mobile data); never chosen for you. |
| `ORCA_PORT` | `6768` | 1024–65535. The server won't start if the port is taken. |
| `ORCA_BIND` | from `ORCA_EXPOSE` | Address to listen on, overriding the choice. |
| `ORCA_PAIRING_ADDRESS` | from `ORCA_EXPOSE` | Address put into pairing links, for example a MagicDNS name. |
| `ORCA_SERVE_ARGS` | empty | Extra arguments for `orca-ide serve`, separated by spaces. |

The server always runs with `--refuse-public`, whatever you set here.

Example:

```sh
mkdir -p ~/.config/horus
printf 'ORCA_EXPOSE=local\nORCA_PORT=7000\n' > ~/.config/horus/orca.env
```

`horus-orca help` lists the commands: `serve` (what the tile runs), `pair
[--mobile]`, `update [vX.Y.Z]`, and anything else, such as `status`, is
passed to `orca-ide`.

## Security model

- **Agents from Orca run without permission prompts by default.** Orca passes
  `--dangerously-skip-permissions` to Claude Code and
  `--dangerously-bypass-approvals-and-sandbox` to Codex. Such an agent can run
  any command as your Linux user, including password-less `sudo`, without
  asking, and anything it reads (a repo, an issue, a web page) can try to
  steer it. Choose **Manual** in Orca's **Settings → Agents → Agent
  Permissions** unless you trust the agent and the task; see
  [Permission prompts are off by default](#permission-prompts-are-off-by-default).
- **A pairing link is a credential.** Anyone who has it can pair and then open
  terminals on your phone as your Linux user. Send it only to the device you
  are pairing, and don't paste it into chats or issues.
- **A paired client is as powerful as you.** It can open terminals, run
  anything your user can, and create new pairing links from those terminals.
  Pair only devices you control.
- **Revoke what you don't use.** In a Bare terminal (or a terminal opened
  from Orca):
  ```sh
  horus-orca pair devices        # list
  horus-orca pair revoke <id>    # disconnects it immediately
  ```
- **Public addresses are always refused** (`--refuse-public`), and every
  client must pair. With Tailscale, the server listens only on the tailnet
  address. Keep your Tailscale ACLs as narrow as you can.
- **Never forward the port to the internet** or put it behind a public
  tunnel.
- **The Horus password lock doesn't stop the server.** The lock covers the
  app's screens after 15 minutes in the background. The server and every
  paired client keep working. To cut access, terminate the session under
  **ACTIVE SESSIONS**, revoke devices, or disconnect Tailscale.
- **Orca's credential store** keeps its sealing key beside the data it
  protects (Orca warns about this when headless). Anything that can read your
  home can read Orca's stored secrets. On Horus that's any process in the
  workspace: PRoot gives no isolation between Linux users, as the
  README's security notes explain.
- Orca's state lives in `~/.config/orca` and `~/.orca` in your Debian home.

## Troubleshooting

**The tile says "Needs a Debian user".** Your signed-in user is Alpine. Add a
Debian user ([Set up](#1-get-a-debian-user)) and switch to it.

**"checksum mismatch … Nothing was installed."** The download didn't match the
SHA-256 the release published. Usually a broken download or a release still
being uploaded. Try again later. If it keeps failing, install the previous
release with `horus-orca update v<previous>` and report it to Orca.

**"release … has no orca-server-sha256sums.txt."** The release is still being
published. Try again in a few minutes.

**"not enough free storage: Orca Server needs about 400 MB".** Free up space
on the phone (the home screen's STORAGE figure shows what's left), then open
the tile again.

**"the downloaded Orca Server does not start here".** The build can't run on
this phone. Nothing was changed; report the message to Horus with your phone
model and Android version.

**"ORCA_EXPOSE=tailscale, but Horus did not report a Tailscale address".**
Connect Tailscale, then reopen the tile. Or remove the line from `orca.env` to
fall back to loopback. The same goes for "ORCA_EXPOSE=lan, but Horus did not
report a Wi-Fi address" with Wi-Fi. Both also happen if you run
`horus-orca serve` yourself in a terminal: only the tile passes the phone's
addresses in.

**Desktop can't connect, or the Tailscale address changed.** Check Tailscale
is connected on both devices. The tile's first lines show the address the
server is using. If it differs from the one you paired with, pair again with
`horus-orca pair` and revoke the old entry.

**"Another orcad … already owns the data root" (exit 78).** An Orca server is
already running for your user. Look for a second Orca Server under **ACTIVE
SESSIONS** and terminate it, or check `pgrep -af orcad` in a Bare terminal.
You don't need to clear a lock left by a server Android killed: the tile
clears it itself when the recorded process can't be one of Horus's. (Orca's
`--reclaim-stale-lock` is for homes shared between machines and doesn't apply
here.)

**The port is in use.** Something else listens on 6768. Set `ORCA_PORT` in
`orca.env`.

**An agent is signed out in Orca.** Open that agent's tile in Horus, sign in,
exit, then start it again from Orca. If it's still signed out, check
`ls -l ~/.claude ~/.codex` in a Bare terminal: if they're real folders rather
than links, they're your own copies; move them aside and reopen the Orca
Server tile.

**Ctrl+C doesn't end the session.** Orca terminals are still open, and Orca
keeps their shells alive on purpose. Terminate the session under **ACTIVE
SESSIONS** to stop everything.

**Sessions die with signal 9 during builds.** That's Android's process limit:
run [`horus tune`](#lift-androids-process-limit-horus-tune), and lower build
parallelism.

**Everything stops when the screen has been off for a while.** Recheck
[Battery](#battery) for both Horus and Tailscale.

## What is verified

| Item | Status |
| :-- | :-- |
| Orca Server runs on Debian 13 under PRoot (ptrace mode, as Horus uses), PTY self-test passes | Lab (x86_64) |
| Start 65–80 s (about 2 min first time), idle about 620 MB over 5 processes, idle CPU about 35% of a core | Lab (x86_64) under PRoot; a phone is probably slower |
| Install: about 45 s to unpack and check, plus the 70 MB download | Lab (x86_64) |
| `status`, `pair` and `pair --mobile` from a second, separately started PRoot reach the running server | Lab (upstream PRoot 5.4, x86_64); Android socket paths expected at 94–100 of about 108 bytes |
| Ctrl+C stops cleanly with no Orca terminals open; with terminals open, the daemon stays and the next start reattaches | Lab |
| A stale lock from a killed server is cleared; a second start while a server runs is refused | From `horus-orca` |
| Orca status hooks work when the agent runs in its own home | Lab with a stand-in for Claude Code; Codex not tested |
| Orca launches Claude Code and Codex with permission prompts off | Observed in the lab; matches Orca's docs |
| Release checksum check, `--version` gate, install layout | From Horus's installer script |
| Sessions survive screen-off via foreground service and wake lock | Existing Horus behaviour for agents; to confirm for hours-long Orca use |
| No session starts at boot; Horus relaunches its sessions when its service comes back | From Horus's code; to confirm for Orca after a reboot |
| `horus tune` commands and scope | From the CLI's code |
| arm64 build runs inside Horus on a real phone, and how long it takes to start | **To confirm on device** |
| Bare terminal `horus-orca pair` reaches the server on a phone | **To confirm on device** |
| Tailscale clients reach the server on the phone's 100.x address | **To confirm on device** |
| Orca Desktop and Orca Mobile pair and stay connected | **To confirm on device** |
| Agents launched from Orca use the tiles' logins | **To confirm on device** |
| Battery drain and heat with the server idle | **To confirm on device** |
| Wi-Fi stays up with the screen off for long periods (Horus holds no Wi-Fi lock) | **To confirm on device** |
| Real memory use with an agent on a 6 GB phone | **To confirm on device** |

## Acceptance checklist

Tick these on your phone. Note the Horus, Orca and Android versions.

- [ ] Orca Server runs in Horus's Debian, and the PTY self-test passes.
- [ ] No VPS and no computer is involved in normal use.
- [ ] No root on the phone.
- [ ] Orca Desktop pairs over Tailscale and opens a project in `/workspace/projects`.
- [ ] Orca Mobile pairs and shows the same server.
- [ ] An agent (Claude Code, Codex or OpenCode) completes a task from Orca, using the tile's login.
- [ ] The agent's permission mode is the one you chose (`pgrep -af claude` shows whether `--dangerously-skip-permissions` is set).
- [ ] Orca creates and uses a git worktree for a repo on the phone.
- [ ] A terminal from Orca runs a build and the tests.
- [ ] With the screen off for 30+ minutes, the agent keeps working and the client reconnects.
- [ ] With the laptop shut, work continues on the phone, and Orca Mobile can still follow it.
- [ ] Memory stays sustainable: `free -m` and the RAM figure don't fall to a few hundred MB during a normal task, and the phone doesn't overheat.
- [ ] Access is private and authenticated: the server is reachable only from the tailnet (or loopback), an unpaired client is refused, and a revoked device is cut off.
- [ ] Recovery works: after a reboot, following [the recovery steps](#recovery-after-a-reboot-or-a-kill) brings the server back and Desktop reconnects without pairing again.
