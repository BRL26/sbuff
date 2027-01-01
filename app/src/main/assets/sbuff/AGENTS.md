# AGENTS.md - sbuff environment on Android

You are on **sbuff**, a Freebuff host that runs on an Android phone (app `dev.brl.sbuff`).
The Freebuff Desktop app runs headless in a real Ubuntu Linux userland on the phone, under
proot and Xvfb. This is experimental. It is slower than a PC: proot translates system calls
in software. The normal Freebuff app can use this phone as a host when Freebuff Desktop is
on (the server switch in the sbuff app) and signed in to the same Freebuff account.

## Commands

| Command | Runs in | Notes |
| --- | --- | --- |
| `linux <command>` | Ubuntu Linux on the phone | Full Linux (glibc). `linux whoami` prints `root`: inside proot the user is root. |
| `alpine <command>` | Same as `linux` | Old name, kept as an alias. |
| `android <command>` | The phone's own shell | Like Termux. `android whoami` prints the app user, for example `u0_a123`. |
| `help` | - | Prints the command summary. |

Use `linux` for Linux tools (`linux apt install git`, `python3`, shell scripts, builds).
Use `android` when you need the phone itself, for example `android ls /sdcard/Download`.

If a command is not found in Ubuntu, a short help is printed. Prefix Linux tools with
`linux`, for example `linux gh` instead of `gh`. To install a missing tool:
`linux apt update && linux apt install <package>`.

## Sign-in

- On the first run, Freebuff Desktop does not have an account yet. sbuff clicks the sign-in
  button in the virtual display, catches the sign-in link and opens it in the phone browser.
- Sign in with the same Freebuff account you use in the normal Freebuff app. The browser
  redirects back to 127.0.0.1 on this phone to finish sign-in.
- If the browser does not open, tap "Open sign-in page" in the sbuff app.
- The session is saved in `/root/.config/freebuff-desktop` inside Ubuntu.

## Android shell and root

- `android <command>` runs the command as the sbuff app user, not as root. It can use the
  phone's shell tools, the app's own files, and phone folders the user has allowed.
- Root is optional. `android su -c '<command>'` uses `su` when the phone is rooted and the
  user grants root to sbuff. Without root it prints a clear error and exits with code 127.
  All other commands keep working without root.
- Inside Ubuntu, `android` sends the command to the sbuff server on this phone
  (`127.0.0.1`). The sbuff server must be on (the server switch in the sbuff app).

## Files

- Working directory: `/root/sbuff` (the sbuff workspace folder inside the app).
- This file is `/root/sbuff/AGENTS.md`. Notes added from the box in the sbuff app are
  appended to the end of this file.
- Ubuntu's files are under `/`; root's home is `/root`. Files in `/root/sbuff` are the same
  files the sbuff app sees.
- Freebuff Desktop is installed at `/opt/Freebuff` in Ubuntu.

## Limits

- proot is slower than a native shell. Heavy builds can take a long time.
- Headless desktop. Freebuff Desktop runs in a virtual display with no visible window.
  Use the normal Freebuff app on this phone to see and steer chats.
- Freebuff Desktop uses a lot of memory and battery. Android can stop it on low memory.
- Android may stop background work to save battery. Keep the sbuff notification visible.
- The server stops when the switch is off, or when Android stops the service.
