"""Prepare an isolated copy of the test server without final reply padding."""
from pathlib import Path
import impacket.smbserver

source=Path(impacket.smbserver.__file__).read_text()
old="padLen = -len(packet) % 8"
new=old+" if idx + 1 < totalPackets else 0"
if new not in source:
    assert source.count(old)==1, "Install impacket 0.13.1 for this test"
    source=source.replace(old,new)
Path("build/fixture_server.py").write_text(source)
