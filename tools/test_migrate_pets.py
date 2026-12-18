import io
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

import yaml

sys.path.insert(0, str(Path(__file__).resolve().parent))
from migrate_pets import migrate


class MigratePetsTest(unittest.TestCase):
    def test_maps_legacy_damage_modifier_and_reviews_unhandled_lines(self):
        with tempfile.TemporaryDirectory() as tmp:
            plugins = Path(tmp)
            pets = plugins / 'LiuPets' / 'Pets' / 'pack'
            mobs = plugins / 'MythicMobs' / 'packs' / 'pack' / 'Mobs'
            pets.mkdir(parents=True)
            mobs.mkdir(parents=True)
            (pets / 'pet_test.yml').write_text('''Id: Pet_Test
MythicMob: Pet_Test
Permission: mcpet.pet_test
Levels:
  common:
    Name: 普通
    ExperienceThreshold: 0
    MaxHealth: 100
    DamageModifier: 2
    ResistanceModifier: 1
    Cooldowns: {Respawn: 15}
  elite:
    Name: 精英
    ExperienceThreshold: 100
    MaxHealth: 150
    DamageModifier: 4
    Cooldowns: {Respawn: 10}
''', encoding='utf-8')
            (mobs / 'mob.yml').write_text('''Pet_Test:
  Type: husk
  Health: 100
  Options:
    MovementSpeed: 0.3
  Skills:
  - model{mid=hana;n=false} @self ~onSpawn
  - skill{s=Pet_Test_Skill} ~onTimer:40
  - effect:sound{s=entity.wolf.ambient;volume=0.6;pitch=0.83} @self ~onTimer:240 0.4
''', encoding='utf-8')
            buffer = io.BytesIO()
            migrate(plugins, buffer)
            with zipfile.ZipFile(io.BytesIO(buffer.getvalue())) as archive:
                pet = yaml.safe_load(archive.read('Pets/pack/pet_test.yml'))
                review = archive.read('review.txt').decode('utf-8')
            self.assertEqual('HUSK', pet['Entity'])
            self.assertEqual(100, pet['Health'])
            self.assertEqual(0.3, pet['Speed'])
            self.assertEqual('hana', pet['Model'])
            self.assertEqual(2, pet['Combat']['Damage'])
            self.assertEqual(1.0, pet['Levels']['common']['DamageMultiplier'])
            self.assertEqual(2.0, pet['Levels']['elite']['DamageMultiplier'])
            self.assertNotIn('DamageModifier', pet['Levels']['common'])
            self.assertEqual(['Pet_Test_Skill'], pet['Skills']['Timer']['40'])
            self.assertIn('待处理 effect:sound', review)


if __name__ == '__main__':
    unittest.main()
