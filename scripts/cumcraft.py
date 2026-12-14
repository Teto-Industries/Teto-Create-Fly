"""Build one disposable Cumcraft Fabric instance without starting Minecraft."""

import argparse
import base64
import hashlib
import json
from pathlib import Path
import shutil
from time import sleep
from urllib.error import URLError
from urllib.request import urlopen
from zipfile import BadZipFile, ZipFile


SERVER_PROPERTIES = """level-name=cumcraft-staging
server-ip=127.0.0.1
server-port=25575
online-mode=true
white-list=true
enable-rcon=false
"""


def selected(mods, side, profile):
    if profile and not any(profile in mod.get('profiles', []) for mod in mods.values()):
        raise ValueError(f'unknown profile: {profile}')
    for name, mod in mods.items():
        if side not in mod['sides'] or name.startswith('create-fly-'):
            continue
        if profile and profile not in mod.get('profiles', [profile]):
            continue
        if not name.endswith('.jar') or Path(name).name != name or '\\' in name:
            raise ValueError(f'invalid jar name: {name}')
        yield name, mod


def download(path, mod):
    for attempt in range(3):
        try:
            return fetch(path, mod)
        except (URLError, ConnectionError, TimeoutError) as error:
            if attempt == 2:
                raise OSError(f'{path.name}: {error}') from error
            path.unlink(missing_ok=True)
            sleep(2 ** attempt)


def fetch(path, mod):
    url = mod['url']
    if not url.startswith('https://'):
        raise ValueError(f'expected HTTPS: {url}')
    digests = [hashlib.sha256(), hashlib.sha512(), hashlib.sha1()]
    with urlopen(url, timeout=60) as response, path.open('xb') as output:
        if not response.geturl().startswith('https://'):
            raise ValueError(f'insecure redirect: {url}')
        for chunk in iter(lambda: response.read(1024 * 1024), b''):
            if output.tell() + len(chunk) > mod['size']:
                raise ValueError(f'oversized download: {path.name}')
            output.write(chunk)
            for digest in digests:
                digest.update(chunk)
    sha256, sha512, sha1 = digests
    sri = 'sha256-' + base64.b64encode(sha256.digest()).decode()
    if (path.stat().st_size != mod['size'] or sri != mod['hash']
            or sha512.hexdigest() != mod['sha512'] or sha1.hexdigest() != mod['sha1']):
        raise ValueError(f'verification failed: {path.name}')


def register(path, installed, side, replacement=False):
    with ZipFile(path) as jar:
        metadata = json.loads(jar.read('fabric.mod.json'))
    mod_id = metadata['id']
    if replacement and mod_id != 'create':
        raise ValueError(f'{path.name}: expected Fabric id create')
    if mod_id in installed:
        raise ValueError(f'duplicate {mod_id}: {path.name} and {installed[mod_id]}')
    if metadata.get('environment', '*') not in ('*', side):
        raise ValueError(f'{path.name}: incompatible with {side}')
    installed[mod_id] = path.name


def stage(args):
    mods = json.loads(args.manifest.read_text())
    downloads = list(selected(mods, args.side, args.profile))
    if not downloads or args.create.suffix != '.jar':
        raise ValueError('expected matching manifest mods and a Create jar')
    target = args.output
    if args.manifest.resolve().parent in target.resolve().parents:
        raise ValueError('output must be outside the manifest directory')
    target.mkdir(mode=0o700)
    try:
        folder = target / 'mods'
        folder.mkdir()
        installed = {}
        for source in [args.create, *sorted(args.suite.glob('*.jar'))]:
            path = folder / source.name
            with source.open('rb') as src, path.open('xb') as dst:
                shutil.copyfileobj(src, dst)
            register(path, installed, args.side, source == args.create)
        missing = {'sable', 'simulated', 'aeronautics', 'offroad'} - installed.keys()
        if missing:
            raise ValueError(f'missing suite jars: {sorted(missing)}')
        for name, mod in downloads:
            disabled = mod.get('disabled', False)
            path = folder / (name + '.disabled' if disabled else name)
            download(path, mod)
            if not disabled:
                register(path, installed, args.side)
        if args.side == 'server':
            (target / 'server.properties').write_text(SERVER_PROPERTIES)
            if 'vmp' in installed:
                # VMP replaces ChunkMap.tick, removing Sable's entity ticking hook.
                config = target / 'config'
                config.mkdir()
                (config / 'vmp.properties').write_text('use_optimized_entity_tracking=false\n')
    except BaseException:
        shutil.rmtree(target)
        raise
    print(f'{target}: {len(installed)} active mods')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--manifest', type=Path, default=Path('../cumcraft/mods.json'))
    parser.add_argument('--side', choices=['client', 'server'], required=True)
    parser.add_argument('--profile', help='client profile; omit on server for all server mods')
    parser.add_argument('--create', type=Path, required=True)
    parser.add_argument('--suite', type=Path, required=True, help='directory of suite and dependency jars')
    parser.add_argument('--output', type=Path, required=True, help='new instance directory')
    args = parser.parse_args()
    if args.side == 'client' and not args.profile:
        parser.error('client requires --profile')
    try:
        stage(args)
    except (OSError, ValueError, BadZipFile, KeyError) as error:
        parser.error(str(error))


if __name__ == '__main__':
    main()
