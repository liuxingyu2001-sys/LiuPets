"""Run with Python 3 + PyYAML. Reads a plugins directory, emits a ZIP on stdout."""
import io
import re
import sys
import zipfile
from pathlib import Path

import yaml


def migrate(plugins):
    pets = plugins / 'LiuPets/Pets'
    files = {p.relative_to(pets): yaml.safe_load(p.read_bytes()) for p in pets.rglob('*.yml')}
    if not files:
        raise ValueError('No pets found')
    wanted = {part.get('MythicMob') for pet in files.values()
              for part in [pet, *(pet.get('Skins') or {}).values()]}
    mobs = {}
    errors = []
    for folder in ('packs', 'mobs'):
        for path in (plugins / 'MythicMobs' / folder).rglob('*.yml'):
            raw = path.read_text(encoding='utf-8-sig', errors='replace')
            if not any(name and name in raw for name in wanted):
                continue
            try:
                data = yaml.safe_load(raw)
            except yaml.YAMLError:
                errors.append(f'无法解析 {path.name}')
                continue
            if isinstance(data, dict):
                for key in wanted.intersection(data):
                    if isinstance(data[key], dict) and 'Type' in data[key]:
                        if key in mobs:
                            raise ValueError(f'重复生物 {key}')
                        mobs[key] = data[key]

    with zipfile.ZipFile(sys.stdout.buffer, 'w', zipfile.ZIP_DEFLATED) as out:
        for path, pet in files.items():
            for part in [pet, *(pet.get('Skins') or {}).values()]:
                name = part.pop('MythicMob', None)
                if not name:
                    continue
                if name not in mobs:
                    raise ValueError(f'缺少生物 {name}')
                mob = mobs[name]
                if part is pet:
                    pet['Entity'] = mob['Type'].upper()
                    if 'Health' in mob:
                        pet['Health'] = mob['Health']
                    if 'MovementSpeed' in mob.get('Options', {}):
                        pet['Speed'] = mob['Options']['MovementSpeed']
                for line in mob.get('Skills', []):
                    model = re.fullmatch(r'model\{mid=([^;}]+)(?:;[^}]*)?\}\s+@self\s+~onSpawn', line, re.I)
                    if model:
                        part['Model'] = model[1]
                        continue
                    match = re.fullmatch(r'skill\{s=([^;}]+)\}\s+~on(Spawn|Interact|Attack|Damaged|Timer:\d+|Signal:[\w-]+)', line, re.I)
                    if not match or part is not pet:
                        errors.append(f'{name} 待处理 {line}')
                        continue
                    trigger, _, arg = match[2].partition(':')
                    group = pet.setdefault('Skills', {})
                    key = trigger.capitalize()
                    if arg:
                        group = group.setdefault('Signals' if key == 'Signal' else key, {})
                        key = arg
                    group.setdefault(key, []).append(match[1])
                if not part.get('Model'):
                    errors.append(f'{name} 未提取模型')
            out.writestr('Pets/' + path.as_posix(), yaml.safe_dump(pet, allow_unicode=True, sort_keys=False))
        out.writestr('review.txt', '\n'.join(errors))


if __name__ == '__main__':
    migrate(Path(sys.argv[1]))
