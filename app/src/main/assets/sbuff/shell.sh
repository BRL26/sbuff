# sbuff: shown when a command is not found inside the Ubuntu environment.
# Loaded by BASH_ENV and ENV (non-interactive and interactive bash), and from
# /etc/profile.d/sbuff.sh and /root/.bashrc. Bash calls command_not_found_handle
# when a command is not found.
command_not_found_handle() {
  printf "sbuff: '%s' is not a command in this Ubuntu environment.\n\n" "${1:-?}" >&2
  printf "Short help:\n" >&2
  printf "  linux <command>    Run a Linux command in Ubuntu. Example: linux gh\n" >&2
  printf "  android <command>  Run a command in the phone's shell. Example: android ls /sdcard\n" >&2
  printf "  help               Show all help.\n" >&2
  printf "\nIf a tool is missing, install it with: linux apt install <package>\n" >&2
  return 127
}
