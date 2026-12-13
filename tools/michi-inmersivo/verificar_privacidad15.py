from pathlib import Path
import xml.etree.ElementTree as ET
root = Path(__file__).resolve().parents[2] / 'app/src/main'
required = {'antired_tamagotchi_db.xml', 'michi_personality_v1.xml', 'michi_routine_v1.xml'}
legacy = ET.parse(root/'res/xml/backup_rules.xml').getroot()
modern = ET.parse(root/'res/xml/data_extraction_rules.xml').getroot()
for name, section in [('Auto Backup', legacy), ('Cloud', modern.find('cloud-backup')), ('Transfer', modern.find('device-transfer'))]:
    assert section is not None
    paths = [e.get('path') for e in section.findall('exclude') if e.get('domain') == 'sharedpref']
    assert required <= set(paths), name
    assert len(paths) == len(set(paths)), name
    print(name + ': exclusiones de los tres almacenes verificadas.')
