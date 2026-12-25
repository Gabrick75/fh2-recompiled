-- Repairs a copy of a car mod's gamedb.slt (main) with the game's own (attached as base). Run by CarPack.java and by
-- tools/car_pack_fix.py; one statement ends at each semicolon at the end of a line.
--
-- Forza Horizon 2 XE v1.2 needs all of it: every car costs 0, the traffic cars are on sale, a car has no model, and
-- the new names are only in the English string table. A text without the "_&" prefix is shown as it is, in any language.

-- The game's own cars: price, name and place in the autoshow as they were.
UPDATE Data_Car SET BaseCost = (SELECT b.BaseCost FROM base.Data_Car b WHERE b.Id = Data_Car.Id)
  WHERE BaseCost <= 0 AND Id IN (SELECT Id FROM base.Data_Car);
UPDATE Data_Car SET
  DisplayName = (SELECT b.DisplayName FROM base.Data_Car b WHERE b.Id = Data_Car.Id),
  ModelShort = (SELECT b.ModelShort FROM base.Data_Car b WHERE b.Id = Data_Car.Id),
  MakeName = (SELECT b.MakeName FROM base.Data_Car b WHERE b.Id = Data_Car.Id),
  IsSelectable = (SELECT b.IsSelectable FROM base.Data_Car b WHERE b.Id = Data_Car.Id)
  WHERE Id IN (SELECT Id FROM base.Data_Car);

-- XE keeps Forza Horizon 1's classes (up to 9) in the new cars; the game has 0 (D) to 6 (X), by performance.
UPDATE Data_Car SET ClassID = COALESCE((
    SELECT MIN(k.Id) FROM base.CarClasses k WHERE k.MaxPerformanceIndex >= Data_Car.PerformanceIndex), ClassID)
  WHERE Id NOT IN (SELECT Id FROM base.Data_Car);

-- New cars without a price: the median of the game's cars of the same class, else 50,000.
UPDATE Data_Car SET BaseCost = COALESCE((
    SELECT MIN(b.BaseCost) FROM base.Data_Car b
    WHERE b.IsSelectable = 1 AND b.ClassID = Data_Car.ClassID AND
      2 * (SELECT COUNT(*) FROM base.Data_Car c
           WHERE c.IsSelectable = 1 AND c.ClassID = b.ClassID AND c.BaseCost <= b.BaseCost) >=
      (SELECT COUNT(*) FROM base.Data_Car d WHERE d.IsSelectable = 1 AND d.ClassID = b.ClassID)), 50000)
  WHERE BaseCost <= 0;

-- Not for sale: XE's Forza Horizon 1 traffic cars, the car without a model and the broken Black Edition.
UPDATE Data_Car SET IsSelectable = 0
  WHERE Id NOT IN (SELECT Id FROM base.Data_Car) AND MediaName IN (
    'CHE_Express_05', 'TOY_CorollaDX_95', 'FOR_Explorer_10', 'DOD_Durango_99', 'TOY_Camry_07', 'FOR_FocusZX4_05',
    'AUD_A4Avant_04', 'GMC_YukonXL_01', 'FOR_F350SuperDuty_08', 'TOY_RAV4Sport_04', 'VOL_XC70_12',
    'MER_S65AMG_12', 'BMW_M3black_10');

-- Names the game's string tables do not have.
UPDATE List_CarMake SET DisplayName = (SELECT b.DisplayName FROM base.List_CarMake b WHERE b.ID = List_CarMake.ID),
    Profile = (SELECT b.Profile FROM base.List_CarMake b WHERE b.ID = List_CarMake.ID)
  WHERE ID IN (SELECT ID FROM base.List_CarMake);
UPDATE List_CarMake SET Profile = '',
    DisplayName = CASE IconPathBase WHEN 'LandRover' THEN 'Land Rover' ELSE IconPathBase END
  WHERE ID NOT IN (SELECT ID FROM base.List_CarMake) AND substr(DisplayName, 1, 2) = '_&';
UPDATE Data_Car SET MakeName = (SELECT m.DisplayName FROM List_CarMake m WHERE m.ID = Data_Car.MakeID)
  WHERE Id NOT IN (SELECT Id FROM base.Data_Car) AND MakeID IN (SELECT ID FROM List_CarMake);
UPDATE Data_Car SET DisplayName = CASE MediaName WHEN 'PAG_ZondaR_10' THEN 'Zonda R'
    WHEN 'MIN_CoupeJCW_12' THEN 'John Cooper Works Coupe' ELSE MediaName END
  WHERE substr(DisplayName, 1, 2) = '_&' AND DisplayName NOT IN (SELECT DisplayName FROM base.Data_Car);
UPDATE Data_Car SET ModelShort = CASE WHEN substr(DisplayName, 1, 2) = '_&' THEN DisplayName
    ELSE DisplayName || ' ''' || substr('0' || (Year % 100), -2) END
  WHERE substr(ModelShort, 1, 2) = '_&' AND ModelShort NOT IN (SELECT ModelShort FROM base.Data_Car);
