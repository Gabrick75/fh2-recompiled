#!/usr/bin/env python3
"""Builds a car pack for Forza Horizon 2 (Xbox 360) from the player's own copy of Forza Horizon 2 Presents Fast & Furious.

Both games share the engine, the car files and the layout of media/db/gamedb.slt. The nine Fast & Furious 7 cars
are not in Forza Horizon 2, so their zips (media/cars, media/wheels) are copied as they are and their rows are
added to a copy of Forza Horizon 2's database. Nothing is written to either game. The result is a folder with the
same layout as any other car mod (media/...), which the "New cars" option of the launcher serves over the game:

  tools/car_pack_ff.py <FH2 folder> <Fast & Furious folder or .zip> <output folder>
  tools/rodar_pc.sh --fh2_carros_pasta=<output folder>

No game file is in the repository: the pack is made from the player's own dumps and is not to be redistributed.
"""
import argparse
import pathlib
import shutil
import sqlite3
import sys
import tempfile
import zipfile

# Names as plain text: a database text without the "_&" prefix is shown as it is, so no string table is needed.
NAMES = {
    "DOD_ChargerFast7_15": "Fast & Furious Charger R/T",
    "JEE_WranglerFast7_13": "Fast & Furious Wrangler Unlimited",
    "PLY_RoadRunnerFast7_70": "Fast & Furious Road Runner",
    "DOD_ChallengerFast7_15": "Fast & Furious Challenger R/T",
    "DOD_ChargerFast7_70": "Fast & Furious Charger Off-Road",
    "PLY_CudaFast7_70": "Fast & Furious 'Cuda",
    "NIS_GTRFast7_12": "Fast & Furious GT-R",
    "TOY_SupraFast7_98": "Fast & Furious Supra",
    "MAS_GhibliFast7_14": "Fast & Furious Ghibli",
}

# Rows of the car itself, by the column that names it. Events, prizes, AI drivers and careers are left out: they
# belong to the other game's story.
CAR_TABLES = {
    "Data_Car": "Id",
    "CameraOverrides": "CarId",
    "CarExceptions": "CarID",
    "CarInvalidDefaultParts": "Ordinal",
    "CarPIOverrides": "CarID",
    "CarPartPositions": "Ordinal",
    "CarUpgradeExceptions": "CarID",
    "Combo_Colors": "Ordinal",
    "Combo_Colors_Exceptions": "Ordinal",
    "Combo_Engines": "Ordinal",
    "Data_Car_Buckets": "CarId",
    "List_AntiSwayPhysics": "Ordinal",
    "List_SpringDamperPhysics": "Ordinal",
    "List_UpgradeAntiSwayFront": "Ordinal",
    "List_UpgradeAntiSwayRear": "Ordinal",
    "List_UpgradeBrakes": "Ordinal",
    "List_UpgradeCarBody": "Ordinal",
    "List_UpgradeDrivetrain": "Ordinal",
    "List_UpgradeEngine": "Ordinal",
    "List_UpgradeMotor": "Ordinal",
    "List_UpgradeRearWing": "Ordinal",
    "List_UpgradeRimSizeFront": "Ordinal",
    "List_UpgradeRimSizeRear": "Ordinal",
    "List_UpgradeSpringDamper": "Ordinal",
    "List_UpgradeTireCompound": "Ordinal",
    "OptionalRallyUpgrades": "Ordinal",
    "StripeColors": "Ordinal",
    "TireMod_FrictionScale": "Ordinal",
    "ToggleActive": "Ordinal",
}


class Game:
    """A game folder, or a zip with one somewhere inside. Paths are relative to it, case ignored."""

    def __init__(self, path):
        path = pathlib.Path(path)
        self.zip = None
        if path.is_file():
            self.zip = zipfile.ZipFile(path)
            names = [i.filename for i in self.zip.infolist() if not i.is_dir()]
        elif path.is_dir():
            self.root = path
            names = [p.relative_to(path).as_posix() for p in path.rglob("*") if p.is_file()]
        else:
            sys.exit(f"{path}: not found")
        database = [n for n in names if n.lower().endswith("media/db/gamedb.slt")]
        if not database:
            sys.exit(f"{path}: no media/db/gamedb.slt inside")
        prefix = len(min(database, key=len)) - len("media/db/gamedb.slt")
        self.files = {n[prefix:].lower(): n for n in names if len(n) > prefix}

    def has(self, name):
        return name.lower() in self.files

    def open(self, name):
        real = self.files[name.lower()]
        return self.zip.open(real) if self.zip else open(self.root / real, "rb")

    def base_name(self, name):
        return self.files[name.lower()].rsplit("/", 1)[-1]

    def copy(self, name, target):
        target.parent.mkdir(parents=True, exist_ok=True)
        with self.open(name) as source, open(target, "wb") as out:
            shutil.copyfileobj(source, out, 1 << 20)


def columns(db, table):
    return [r[1] for r in db.execute(f'PRAGMA table_info("{table}")')]


def actual(db, table, name):
    """The table's own spelling of a column, or None (CarBodyID, CarBodyId and CarbodyId all exist)."""
    return next((c for c in columns(db, table) if c.lower() == name.lower()), None)


class Merge:
    def __init__(self, source, target):
        self.source, self.target = source, target
        self.tables = {r[0] for r in source.execute("SELECT name FROM sqlite_master WHERE type='table'")}
        self.tables &= {r[0] for r in target.execute("SELECT name FROM sqlite_master WHERE type='table'")}
        self.added = {}
        self.conflicts = []

    def rows(self, table, column, values):
        """Adds the rows of `table` whose `column` is in `values`, and returns them as dictionaries. A row whose
        primary key the target already has stays the target's."""
        if table not in self.tables or not values:
            return []
        column = actual(self.source, table, column)
        theirs, ours = columns(self.source, table), columns(self.target, table)
        shared = [c for c in theirs if c in ours]
        key = [r[1] for r in self.target.execute(f'PRAGMA table_info("{table}")') if r[5]]
        quoted = ", ".join(f'"{c}"' for c in shared)
        marks = ", ".join("?" * len(values))
        found = []
        for row in self.source.execute(f'SELECT {quoted} FROM "{table}" WHERE "{column}" IN ({marks})', list(values)):
            data = dict(zip(shared, row))
            found.append(data)
            same = key or shared
            where = " AND ".join(f'"{c}" IS ?' for c in same)
            present = self.target.execute(f'SELECT {quoted} FROM "{table}" WHERE {where}',
                                          [data[c] for c in same]).fetchone()
            if present is None:
                self.target.execute(f'INSERT INTO "{table}" ({quoted}) VALUES ({", ".join("?" * len(shared))})', row)
                self.added[table] = self.added.get(table, 0) + 1
            elif tuple(present) != tuple(row):
                self.conflicts.append((table, tuple(data[c] for c in same)))
        return found

    def family(self, prefix, column, values):
        """Every table of a family of parts (List_UpgradeEngine*, ...) that has the column."""
        found = []
        for table in sorted(self.tables):
            if table.startswith(prefix) and table not in CAR_TABLES and actual(self.source, table, column):
                found += [(table, r) for r in self.rows(table, column, values)]
        return found


def pick(rows, name):
    return {v for r in rows for c, v in r.items() if c.lower() == name.lower() and v is not None}


def merge_cars(source, target, cars):
    merge = Merge(source, target)
    own = {table: merge.rows(table, column, cars) for table, column in CAR_TABLES.items()}

    bodies = pick(own["List_UpgradeCarBody"], "CarBodyID")
    merge.rows("Data_CarBody", "Id", bodies)
    parts = merge.family("List_UpgradeCarBody", "CarBodyID", bodies)

    drivetrains = pick(own["List_UpgradeDrivetrain"], "DrivetrainID")
    merge.rows("Data_Drivetrain", "DrivetrainID", drivetrains)
    merge.family("List_UpgradeDrivetrain", "DrivetrainID", drivetrains)

    engines = pick(own["List_UpgradeEngine"], "EngineID")
    merge.rows("Data_Engine", "EngineID", engines)
    merge.rows("List_NAEngineUpgradeTorque", "EngineID", engines)
    engine_parts = [r for _, r in merge.family("List_UpgradeEngine", "EngineID", engines)]

    # What those rows point to and Forza Horizon 2 may lack.
    curves = {v for r in engine_parts for c, v in r.items() if "torquecurve" in c.lower() and c.lower().endswith("id")}
    merge.rows("List_TorqueCurve", "TorqueCurveID", curves - {None})
    aero = pick(own["List_UpgradeRearWing"] + [r for _, r in parts], "AeroPhysicsID")
    merge.rows("List_AeroPhysics", "AeroPhysicsID", aero)
    merge.rows("List_Wheels", "ID", pick(own["Data_Car"], "StockWheelID"))
    merge.rows("List_CarMake", "ID", pick(own["Data_Car"], "MakeID"))
    return merge


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("fh2", help="extracted Forza Horizon 2 folder")
    parser.add_argument("ff", help="Fast & Furious folder, or a .zip of it")
    parser.add_argument("output", help="folder to create")
    args = parser.parse_args()

    out = pathlib.Path(args.output)
    if out.exists() and any(out.iterdir()):
        sys.exit(f"{out}: not empty")
    fh2, ff = Game(args.fh2), Game(args.ff)

    database = out / "media" / "db" / "gamedb.slt"
    fh2.copy("media/db/gamedb.slt", database)
    with tempfile.TemporaryDirectory() as scratch:
        theirs = pathlib.Path(scratch) / "gamedb.slt"
        ff.copy("media/db/gamedb.slt", theirs)
        source = sqlite3.connect(theirs)
        target = sqlite3.connect(database)
        taken = {r[0] for r in target.execute("SELECT Id FROM Data_Car")}
        cars = {}
        for car, media in source.execute("SELECT Id, MediaName FROM Data_Car WHERE IsDrivable = 1"):
            if media in NAMES and car not in taken and ff.has(f"media/cars/{media}.zip"):
                cars[car] = media
        if not cars:
            sys.exit("No car to add: is the second argument the Fast & Furious game?")

        merge = merge_cars(source, target, list(cars))
        for car, media in cars.items():
            target.execute("UPDATE Data_Car SET DisplayName = ?, ModelShort = ?, IsSelectable = 1, IsInstalled = 1, "
                           "IsPurchased = 1, ContentId = 0 WHERE Id = ?", (NAMES[media], NAMES[media], car))
        target.commit()
        target.execute("VACUUM")
        if target.execute("PRAGMA integrity_check").fetchone()[0] != "ok":
            sys.exit("The new database is damaged")
        source.close()
        target.close()

    for media in cars.values():
        for folder in ("cars", "wheels"):
            name = f"media/{folder}/{media}.zip"
            if ff.has(name):
                ff.copy(name, out / "media" / folder / ff.base_name(name))

    for table, count in sorted(merge.added.items()):
        print(f"  {table}: +{count}")
    for table, key in merge.conflicts:
        print(f"  {table} {key}: Forza Horizon 2's row kept")
    print(f"{len(cars)} cars in {out}: {', '.join(sorted(cars.values()))}")


if __name__ == "__main__":
    main()
