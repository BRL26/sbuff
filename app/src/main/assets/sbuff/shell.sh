# sbuff: shown when a command is not found inside the Alpine environment.
# Loaded by BASH_ENV and ENV (non-interactive bash, interactive ash), and from
# /etc/profile.d/sbuff.sh and /root/.bashrc. BusyBox ash and bash both call
# command_not_found_handle when a command is not found.
command_not_found_handle() {
  printf "sbuff: '%s' is not a command in this Alpine environment.\n\n" "${1:-?}" >&2
  printf "Short help:\n" >&2
  printf "  alpine <command>   Run a Linux command in Alpine. Example: alpine gh\n" >&2
  printf "  android <command>  Run a command in the phone's shell. Example: android ls /sdcard\n" >&2
  printf "  help               Show all help.\n" >&2
  printf "\nIf a tool is missing, install it with: alpine apk add <package>\n" >&2
  return 127
}
