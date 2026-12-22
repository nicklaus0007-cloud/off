"""Relit les fichiers produits par OFF avec des bibliothèques indépendantes. Usage : office.py DOSSIER"""
import sys
from pathlib import Path

import docx
import openpyxl
import pptx

folder = Path(sys.argv[1])
found = 0
for path in sorted(folder.iterdir()):
    if path.suffix == '.docx':
        text = '\n'.join(p.text for p in docx.Document(path).paragraphs)
        assert len(text) > 10, path
        print(path.name, repr(text[:160]))
    elif path.suffix == '.xlsx':
        rows = [row for sheet in openpyxl.load_workbook(path) for row in sheet.iter_rows(values_only=True)]
        assert rows, path
        print(path.name, rows[:4])
    elif path.suffix == '.pptx':
        slides = pptx.Presentation(path).slides
        assert len(slides) and all(len(s.shapes) == 1 for s in slides), path
        print(path.name, len(slides), 'diapositive(s)')
    else:
        continue
    found += 1
assert found >= 3, f'{found} fichier(s) Office seulement'
