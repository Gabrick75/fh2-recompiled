#!/usr/bin/env python3
"""The repaired database of a car mod, as the launcher makes it on Android, for a run on the PC:

  tools/car_pack_fix.py <mod folder> <FH2 folder> <output gamedb.slt>
  tools/rodar_pc.sh --fh2_carros_pasta=<mod folder> --fh2_carros_banco=<output gamedb.slt>

The rules are in android/app/src/main/assets/car_pack.sql. Neither folder is written to.
"""
import pathlib
import shutil
import sqlite3
import sys

SQL = pathlib.Path(__file__).resolve().parent.parent / "android/app/src/main/assets/car_pack.sql"


def database(folder):
    found = [p for p in pathlib.Path(folder).rglob("*")
             if p.name.lower() == "gamedb.slt" and p.parent.name.lower() == "db" and p.parent.parent.name.lower() == "media"]
    if not found:
        sys.exit(f"{folder}: no media/db/gamedb.slt inside")
    return min(found, key=lambda p: len(p.parts))


def main():
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    mod, game, output = database(sys.argv[1]), database(sys.argv[2]), pathlib.Path(sys.argv[3])
    output.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(mod, output)
    db = sqlite3.connect(output)
    db.execute("ATTACH ? AS base", (str(game),))
    lines = [line for line in SQL.read_text().splitlines() if not line.startswith("--")]
    for statement in "\n".join(lines).split(";\n"):
        if statement.strip():
            print(db.execute(statement).rowcount, "rows:", " ".join(statement.split())[:70])
    db.commit()
    new = "Id NOT IN (SELECT Id FROM base.Data_Car)"
    print(db.execute(f"SELECT COUNT(*) FROM Data_Car WHERE {new}").fetchone()[0], "new cars,",
          db.execute(f"SELECT COUNT(*) FROM Data_Car WHERE {new} AND IsSelectable = 1").fetchone()[0], "for sale")
    db.close()


if __name__ == "__main__":
    main()
