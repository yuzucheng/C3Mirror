"""One-time owner installation on parked AGNOS C3 devices. Never patch the fork."""
import os
import socket
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile

STATE = Path('/data/c3mirror')
CP = Path('/data/openpilot')
PYTHON = Path('/usr/local/venv/bin/python')
FILES = ('watchdog.py','server.py','display.py','audio.py','encoder.py','scanout.c',
         'c3mirror_hook.py','boot.py','autostart.sh')


def main():
  if sys.argv[1:] not in (['install'], ['install-start']):
    raise SystemExit('Run python3 C3Mirror-Portable.pyz install on a parked C3. See README first.')
  if not Path('/AGNOS').is_file() or not Path('/TICI').is_file():
    raise SystemExit('Requires AGNOS on comma three / three X')
  if any((Path('/data/params/d')/p).read_text().strip() != expected
         for p, expected in [('IsOffroad','1'), ('IsOnroad','0')]):
    raise SystemExit('Park and power down the ignition first.')
  if 'tools/c3mirror/device/watchdog.py' in (CP/'launch_chffrplus.sh').read_text():
    raise SystemExit('Already bundled. No installation required.')
  if STATE.exists() or STATE.is_symlink():
    raise SystemExit('Existing C3 Mirror directory preserved. No changes made.')
  os.umask(0o077)
  os.environ['PYTHONPATH'] = f'{CP}/pydeps:{CP}'
  with tempfile.TemporaryDirectory(dir=STATE.parent) as tmp:
    work = Path(tmp)/'c3mirror'
    work.mkdir()
    with zipfile.ZipFile(sys.argv[0]) as archive:
      for name in FILES:
        (work/name).write_bytes(archive.read(name))
    (work/'autostart.sh').chmod(0o700)
    subprocess.run([PYTHON, '-B', '-c', """
import aiohttp, numpy, av, watchdog as wd
from pathlib import Path
import shutil
if not wd.supported() or wd.serving() or not shutil.which('openssl'):
  raise SystemExit('Unsupported model, busy port or missing OpenSSL')
if not wd.integrated():
  if not wd.scanout(Path.cwd()):
    raise SystemExit('Direct screen capture unavailable')
  av.CodecContext.create('libx264','w')
  print('No compatible UI hook. View-only mode.')
wd.credentials(Path.cwd())
"""], cwd=work, check=True)
    work.rename(STATE)
    try:
      subprocess.run([PYTHON,'-B','boot.py','enable'],cwd=STATE,check=True)
    except subprocess.CalledProcessError:
      STATE.rename(work)
      raise
  print('C3M_INSTALLED', flush=True)
  if sys.argv[1] == 'install-start':
    # Boot remains the fallback on systems that end processes with the SSH session.
    import time
    import ssl
    import http.client
    proc = subprocess.Popen([STATE/'autostart.sh'], cwd=STATE, start_new_session=True,
                            stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    ctx = ssl.create_default_context(cafile=str(STATE/'cert.pem'))
    for _ in range(20):
      if proc.poll() is not None:
        break
      try:
        with socket.create_connection(('127.0.0.1',8743), timeout=1) as raw:
          with ctx.wrap_socket(raw,server_hostname='C3Mirror') as tls:
            tls.sendall(b'GET /preview HTTP/1.0\r\nHost: localhost\r\n\r\n')
            response = http.client.HTTPResponse(tls)
            response.begin()
            if response.status == 401:
              print('C3M_STARTED')
              return
      except (OSError,http.client.HTTPException):
        pass
      time.sleep(1)
  print('Installed. Restart while parked. To disable run python3 /data/c3mirror/boot.py disable and reboot.')


if __name__ == '__main__':
  main()
