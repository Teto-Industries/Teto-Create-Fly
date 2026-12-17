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
        if side not in mod['sides'] or name.startswith(('teto-create-fly-', 'create-fly-')):
            continue
        if profile and profile not in mod.get('profiles', [profile]):
            continue
        if not name.endswith('.jar') or Path(name).name != name or '\\' in name:
            raise ValueError(f'invalid jar name: {name}')
        yield name, mod


# Stable Sodium requires a newer Iris than Voxy allows. Keep both trials opt-in.
VOXY_REMOVE = {
    'sodium-fabric-0.9.2+mc26.3.jar', 'sodium-extra-fabric-0.9.5+mc26.3.jar',
    'bbe-fabric-1.4.0+mc26.3-mod.jar', 'moreculling-fabric-26.3-1.9.1.jar',
    'iris-fabric-1.11.7+mc26.3.jar', 'EuphoriaPatcher-1.11.7-r5.10.1-fabric.jar',
}
VOXY_ADD = {
    'sodium-fabric-0.9.4+mc26.3.jar', 'sodium-extra-fabric-0.9.7+mc26.3.jar',
    'bbe-fabric-1.4.1+mc26.3-mod.jar', 'moreculling-fabric-26.3-1.9.2.jar',
}


VOXY_PIN = {
    'url': 'https://cdn.modrinth.com/data/fxxUqruK/versions/5tsTC1sY/voxy-0.2.21-beta.jar',
    'size': 16703281,
    'hash': 'sha256-uMQxr0LNEAraaR35Yu03y0vfvFoTphWdNE3/WTSLusw=',
    'sha1': 'aa67d42e163f25edacc9d69ebbfa4e7312288f3c',
    'sha512': 'b9620d4afcc465e62ee4fa1542f53bd509a645d122bfb1175f3928db8625da3d'
              '1daca0a1389e932d31d5d9a03a98ddc454d3a6cbc6db3b608fff8e5ffb61a28b',
}
# Sodium beta.3 changed the terrain shader contract used by Iris 1.11.7.
SODIUM_BETA = 'sodium-fabric-0.9.3-beta.1+mc26.3.jar'
SODIUM_BETA_PIN = {
    'url': 'https://cdn.modrinth.com/data/AANobbMI/versions/g6ju16VJ/sodium-fabric-0.9.3-beta.1%2Bmc26.3.jar',
    'size': 1912496,
    'hash': 'sha256-hM25DSc6rbwAzdvMgu3m5E/TOsY18jwdQ/7CjMQ7m9Y=',
    'sha1': '1e6aec741b4134258ba1d7d458bae96a2e8e187e',
    'sha512': '884a1ef0ce0e69d565d41a1359070a8d4f8589a086b565540defdb4741985053'
              '077dfd0f2a56898ce60510720a9f95dd8ba220a9a6340b6e0cf5cb12352e2419',
}


def voxy_trial(mods, downloads, shaders):
    dh = dict(selected(mods, 'client', 'dh-opengl'))
    active = {name for name, mod in downloads.items() if not mod.get('disabled')}
    base = {'voxy-0.2.20-beta.jar', 'voxy-server-side-fabric.jar'}
    iris = {'iris-fabric-1.11.7+mc26.3.jar', 'EuphoriaPatcher-1.11.7-r5.10.1-fabric.jar'}
    # Match exactly one renderer generation before substituting pins. Beta.3
    # already ships the current BBE and MoreCulling, but not Sodium Extra.
    if 'sodium-fabric-0.9.3-beta.3+mc26.3.jar' in active:
        renderer = {'sodium-fabric-0.9.3-beta.3+mc26.3.jar', 'bbe-fabric-1.4.1+mc26.3-mod.jar',
                    'moreculling-fabric-26.3-1.9.2.jar'}
    else:
        renderer = VOXY_REMOVE - iris
    families = ('sodium-', 'bbe-', 'moreculling-', 'iris-', 'euphoriapatcher-', 'voxy-')
    pins = {name for name in active if name.lower().startswith(families)}
    pins.discard('sodium-shadowy-path-blocks-fabric-8.1.0.jar')  # shared across all profiles
    additions = set() if shaders else VOXY_ADD
    if pins != base | iris | renderer or any(name not in dh or dh[name].get('disabled') for name in additions):
        raise ValueError('Voxy or DH pins changed; recheck renderer compatibility')
    remove = renderer if shaders else renderer | iris
    trial = {name: mod for name, mod in downloads.items() if name not in remove}
    trial.update({name: dh[name] for name in sorted(additions)})
    if shaders:
        trial[SODIUM_BETA] = SODIUM_BETA_PIN
    else:
        del trial['voxy-0.2.20-beta.jar']
        trial['voxy-0.2.21-beta.jar'] = VOXY_PIN
    return trial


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
        # Like Loader, allow literal line breaks in upstream descriptions.
        metadata = json.loads(jar.read('fabric.mod.json'), strict=False)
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
    downloads = dict(selected(mods, args.side, args.profile))
    if args.voxy_without_shaders or args.voxy_with_iris:
        downloads = voxy_trial(mods, downloads, args.voxy_with_iris)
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
        for name, mod in downloads.items():
            disabled = mod.get('disabled', False)
            path = folder / (name + '.disabled' if disabled else name)
            download(path, mod)
            if not disabled:
                register(path, installed, args.side)
        if args.side == 'server':
            (target / 'server.properties').write_text(SERVER_PROPERTIES)
        else:
            config = target / 'config'
            if 'presencefootsteps' in installed:
                (config / 'presencefootsteps').mkdir(parents=True)
            if 'tweakeroo' in installed:
                config.mkdir(exist_ok=True)
                (config / 'tweakeroo.json').write_text('{}\n')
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
    trial = parser.add_mutually_exclusive_group()
    trial.add_argument('--voxy-without-shaders', action='store_true',
                       help='stage Voxy 0.2.21-beta with Sodium 0.9.4 and without Iris or EuphoriaPatcher')
    trial.add_argument('--voxy-with-iris', action='store_true',
                       help='keep Iris and EuphoriaPatcher, use Sodium 0.9.3-beta.1 without Sodium Extra, BBE or MoreCulling')
    args = parser.parse_args()
    if (args.voxy_without_shaders or args.voxy_with_iris) and (args.side != 'client' or args.profile != 'voxy-opengl'):
        parser.error('Voxy trials require --side client --profile voxy-opengl')
    if args.side == 'client' and not args.profile:
        parser.error('client requires --profile')
    try:
        stage(args)
    except (OSError, ValueError, BadZipFile, KeyError) as error:
        parser.error(str(error))


if __name__ == '__main__':
    main()
