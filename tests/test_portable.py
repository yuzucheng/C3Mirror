"""Exercise the embedded installer with disposable AGNOS paths and loopback TLS."""
from pathlib import Path
import importlib.util
import os
import socket
import subprocess
import sys
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[1]


@unittest.skipUnless(all(importlib.util.find_spec(n) for n in ('aiohttp','numpy','av')), 'requires streaming dependencies')
class PortableInstall(unittest.TestCase):
  def test_first_boot(self):
    with tempfile.TemporaryDirectory() as tmp:
      root = Path(tmp).resolve()
      data = root/'data'
      for name in ('TICI','AGNOS'):
        (root/name).touch()
      (root/'model').write_bytes(b'comma tici\0')
      params = data/'params/d'
      params.mkdir(parents=True)
      cp = data/'openpilot'
      ui = cp/'openpilot/system/ui/lib'
      ui.mkdir(parents=True)
      (cp/'launch_chffrplus.sh').write_text('echo original')
      (ui/'application.py').write_text('mirror.tick(app, events)')
      (ui/'c3mirror_hook.py').write_bytes((ROOT/'device/c3mirror_hook.py').read_bytes())
      boot = data/'continue.sh'
      state = data/'c3mirror'
      source = root/'package.pyz'
      fixture = root/'fixture.pyz'
      with socket.socket() as sock:
        sock.bind(('127.0.0.1',0))
        port = sock.getsockname()[1]
      subprocess.run([sys.executable,'-B',ROOT/'portable/build.py',source],check=True)
      with zipfile.ZipFile(source) as src, zipfile.ZipFile(fixture,'w') as dst:
        for name in src.namelist():
          text = src.read(name).decode()
          if name != 'c3mirror_hook.py':
            for old,new in [('/data/',str(data)+'/'),('/AGNOS',str(root/'AGNOS')),('/TICI',str(root/'TICI')),
                            ('/sys/firmware/devicetree/base/model',str(root/'model')),('/dev/shm/c3mirror',str(root/'ipc')),
                            ('/tmp/c3mirror-portable.log',str(root/'log')),('/usr/local/venv/bin/python',sys.executable),
                            ('0.0.0.0','127.0.0.1'),('8743',str(port)),('/sys/class/backlight',str(root/'bl'))]:
              text = text.replace(old,new)
          if name == 'watchdog.py':
            text = text.replace('binary = scanout(state)','binary = None').replace("shutil.which('avahi-publish')",'False')
          else:
            text = text.replace('/dev/shm/c3mirror',str(root/'ipc'))
            (ui/name).write_text(text)
          dst.writestr(name,text)
      def run():
        result = subprocess.run([sys.executable,fixture,'install-start'],capture_output=True,text=True,
                                env=dict(os.environ,C3_TEST='1'),timeout=50)
        return result.stdout+result.stderr
      (params/'IsOffroad').write_text('0')
      (params/'IsOnroad').write_text('1')
      self.assertIn('Park and power down',run())
      self.assertFalse(state.exists())
      (params/'IsOffroad').write_text('1')
      (params/'IsOnroad').write_text('0')
      boot.write_text('custom')
      self.assertIn('Unexpected launcher',run())
      self.assertEqual(boot.read_text(),'custom')
      self.assertFalse(state.exists())
      original = f'#!/usr/bin/env bash\n\ncd {cp}\nexec ./launch_openpilot.sh\n'
      boot.write_text(original)
      try:
        self.assertIn('C3M_STARTED',run())
        self.assertIn('autostart.sh',boot.read_text())
        self.assertIn('Existing C3 Mirror',run())
        subprocess.run([sys.executable,state/'boot.py','disable'],check=True)
        self.assertEqual(boot.read_text(),original)
      finally:
        if state.is_dir():
          (state/'disabled').touch()
          import time
          time.sleep(2)
