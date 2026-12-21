#!/bin/sh
# The token is read without echo and never enters shell arguments.
python3 - "$@" <<'PY'
import getpass
import hashlib
import ipaddress
import re
import secrets
import socket
import ssl
import sys
import warnings

warnings.simplefilter("error", getpass.GetPassWarning)


def transfer():
    with open("/dev/tty", "r") as terminal:
        def ask(prompt):
            print(prompt, end="", flush=True)
            return terminal.readline().strip()

        print("Portal Home · Paste Muse token over Wi-Fi")
        print("On the Portal, open Launcher settings → Muse display → Bluetooth pairing → Use Mac transfer helper.")
        host = ipaddress.IPv4Address(ask("Portal address shown on screen: "))
        if not (host in ipaddress.IPv4Network("192.168.0.0/16")
                or host in ipaddress.IPv4Network("10.0.0.0/8")
                or host in ipaddress.IPv4Network("172.16.0.0/12")):
            raise ValueError("Enter the Portal’s private Wi-Fi address.")

        # The listener uses a temporary certificate. Compare its fingerprint
        # out of band before any token is read or sent.
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
        context.check_hostname = False
        context.verify_mode = ssl.CERT_NONE
        context.minimum_version = ssl.TLSVersion.TLSv1_2
        with socket.create_connection((str(host), 8765), timeout=8) as connection:
            with context.wrap_socket(connection, server_hostname=str(host)) as channel:
                fingerprint = hashlib.sha256(channel.getpeercert(binary_form=True)).hexdigest()[:20].upper()
                groups = " ".join(fingerprint[index:index + 4] for index in range(0, 20, 4))
                print(f"Fingerprint: {groups}")
                if ask("Does it exactly match the Portal screen? [y/N] ").lower() != "y":
                    print("Transfer cancelled.")
                    return
                token = getpass.getpass("Paste your SDK token here (hidden): ").strip()
                if not re.fullmatch(r"mgst_[A-Za-z0-9_-]{42}[AEIMQUYcgkosw048]", token):
                    raise ValueError("This does not look like a complete Muse Gadget SDK token.")
                code = f"{secrets.randbelow(1000000):06d}"
                channel.sendall((code + token).encode("ascii"))
                if channel.recv(1) != b"\x01":
                    raise OSError("The Portal did not accept the token.")
                print(f"Confirmation code: {code}")
                print("Check the code on the Portal, then tap Use token and start Bluetooth pairing.")


try:
    transfer()
except (ValueError, OSError, EOFError, getpass.GetPassWarning) as error:
    print(f"Transfer stopped. {error}")
    sys.exit(1)
PY
result=$?
printf '\nPress Return to close. '
read -r unused < /dev/tty
exit "$result"
