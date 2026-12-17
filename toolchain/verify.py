import json,sys
from pathlib import Path
base=Path(__file__).resolve().parent
sys.path.insert(0,str(base/'deps'))
from elftools.elf.elffile import ELFFile
with open(sys.argv[1],"rb") as f:
 elf=ELFFile(f)
 assert elf['e_machine']=='EM_ARM' and (elf['e_flags'] & 0x600)==0x200 and elf.elfclass==32 and elf.little_endian
 assert any(p['p_type']=='PT_INTERP' and p.get_interp_name()=='/lib/ld-linux.so.3' for p in elf.iter_segments())
 shared=[tag.needed for tag in elf.get_section_by_name('.dynamic').iter_tags('DT_NEEDED')]
 print('ARM32 EABI softfp, /lib/ld-linux.so.3. Dynamic imports:',', '.join(shared))
 vv=elf.get_section_by_name('.gnu.version_r')
 versions={a.entry['vna_other']:a.name for _,arr in vv.iter_versions() for a in arr} if vv else {}
 table=elf.get_section_by_name('.gnu.version')
 imported=set()
 for i,s in enumerate(elf.get_section_by_name('.dynsym').iter_symbols()):
    if s['st_shndx']!='SHN_UNDEF' or not s.name or s['st_info']['bind']=='STB_WEAK':continue
    suffix=versions.get(table.get_symbol(i).entry['ndx']) if table else None
    imported.add(s.name+('@'+suffix if suffix else ''))
errors=0
for profile in ['W18R','W19P']:
 libs={}
 for file in (base/'fw').glob('*'+profile+'*.json'):
    d=json.loads(file.read_text())
    libs[d['name']]=set(d['symbols'])
 missing_libs=set(shared)-set(libs)
 exports=set().union(*(libs.get(name,set()) for name in shared))
 missing=imported-exports
 print(profile, 'required imports:',len(imported),'unresolved:',len(missing)+len(missing_libs))
 if missing or missing_libs:
    print('Missing libraries:',sorted(missing_libs),'Missing imports:',sorted(missing))
    errors+=1
sys.exit(int(errors>0))
