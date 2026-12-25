"""Run seed on an empty API 26 Google APIs emulator after opening the old debug APK.
Run check after adb install -r and launching the new build. Requires adb, ffmpeg.
"""
import base64
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import uuid

pkg = 'com.example.ytmusicplayer'
mode, serial, snapshot = sys.argv[1:]
if mode not in ('seed', 'check') or not serial.startswith('emulator-'):
    sys.exit('Use seed or check with a dedicated emulator.')
base = ['adb', '-s', serial]


def adb(*args, data=None):
    return subprocess.check_output(base + list(args), input=data)


def app(*args, data=None):
    if data is None:
        return adb('exec-out', 'run-as', pkg, *args)
    return adb('shell', '-T', 'run-as', pkg, *args, data=data)


def sql(query):
    return app('sqlite3', 'databases/playlist_database', data=query.encode()).decode().strip()


def put(path, data):
    app('sh', '-c', "'base64 -d > " + path + "'", data=base64.encodebytes(data))
    assert app('cat', path) == data


if adb('emu', 'avd', 'name').splitlines()[0] != b'MintFixture26':
    sys.exit('Expected MintFixture26.')
adb('shell', 'am', 'force-stop', pkg)
if mode == 'seed':
    if sql('select count(*) from playlists;') != '0' or Path(snapshot).exists():
        sys.exit('Expected an empty fixture and a new snapshot path.')
    app('mkdir', '-p', 'files', 'shared_prefs', 'no_backup/sing-recordings')
    put('shared_prefs/karaoke.xml', b'<map><boolean name="automatic" value="false"/></map>')
    for i, name in enumerate(['夜行電台', 'Morning light', 'Study', '慢時光', 'After hours', '粤語', '收藏', 'Sunday'], 1):
        sql(f"insert into playlists values ({i},'{name}',{i-1});")
    for i, title in enumerate(['紙飛機', 'Sea Glass', '小巷的雨', 'Daybreak'], 1):
        audio = subprocess.check_output(['ffmpeg', '-v', 'error', '-f', 'lavfi', '-i',
                                         f'sine=frequency={180+i*30}:duration=60',
                                         '-af', 'volume=0.05', '-f', 'mp3', '-'])
        path = f'/data/user/0/{pkg}/files/test{i}.mp3'
        put(path, audio)
        sql(f"insert into playlist_items values ({i},1,'fixture{i}','{title}','Studio {i}','','{path}',{i-1});")
        if i == 1:
            stamp = int(app('stat', '-c', '%Y', path)) * 1000
            app('touch', '-d', '@'+str(stamp//1000), path)
            key = uuid.UUID(bytes=hashlib.md5(path.encode()).digest(), version=3)
            folder = f'no_backup/karaoke-v1/{key}-{len(audio)}-{stamp}/'
            app('mkdir', '-p', folder)
            put(folder+'backing.mp3', audio)
            put(folder+'voice.mp3', audio)
            lines = ['窗邊有張紙', '折出一雙翅膀', '風從南邊來', '飛向藍色屋頂', '落在小貓身旁']
            cues = [dict(ms=i*3000+j*450, text=c) for i, line in enumerate(lines*4) for j, c in enumerate(line)]
            put(folder+'lyrics-v3.json', json.dumps(cues, ensure_ascii=False).encode())
    put('no_backup/sing-recordings/test.mp3', audio)
    sql("""with recursive n(x) as (values(1) union all select x+1 from n where x<500)
        insert into playlist_items(playlistId,videoId,title,channelName,thumbnailUrl,position)
        select 3,'large'||x,'Track '||x,'Fixture','',x from n;""")

rows = sql('select * from playlists order by position; select * from playlist_items order by playlistId,position;')
files = app('find', 'files', 'no_backup', '-type', 'f').decode().splitlines()
state = dict(rows=rows, files={p: hashlib.sha256(app('cat', p)).hexdigest() for p in files if 'test' in p or 'karaoke-v1' in p},
             preference=app('cat', 'shared_prefs/karaoke.xml').decode())
assert len(state['files']) == 8 and len(rows.splitlines()) == 512
if mode == 'seed':
    Path(snapshot).write_text(json.dumps(state))
else:
    assert state == json.loads(Path(snapshot).read_text())
print(mode, len(state['files']), 'files and', len(rows.splitlines()), 'rows')
