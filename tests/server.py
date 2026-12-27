from pathlib import Path
from PIL import Image
from fixture_server import SimpleSMBServer
from impacket.ntlm import compute_lmhash,compute_nthash
base=Path('build/fixture')
(base/'My folder').mkdir(parents=True,exist_ok=True)
im=Image.new('RGB',(600,400),'orange')
ex=Image.Exif()
ex[274]=6
im.save(base/'My folder'/'orange.jpg',exif=ex)
from landscape import draw_scene
draw_scene(base/'blue.png')
server=SimpleSMBServer(listenAddress='127.0.0.1',listenPort=1445)
server.addShare('photos',str(base.resolve()),readOnly='yes')
server.setSMB2Support(True)
server.addCredential('viewer',0,compute_lmhash('sample'),compute_nthash('sample'))
server.start()
