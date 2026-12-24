-- ===========================================================================
-- MEDIADB - Stufe A2 / 32: Trigger des Katalogs fuer Mediatabellen
-- ===========================================================================

PROMPT
PROMPT === 32 MEDIADB: Trigger (Generator) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE TRIGGER mdb_mediatabelle_biu
  BEFORE INSERT OR UPDATE ON mdb_mediatabelle
  FOR EACH ROW
BEGIN
  IF INSERTING THEN
    IF :NEW.tabelle_id IS NULL THEN
      :NEW.tabelle_id := mdb_mediatabelle_seq.NEXTVAL;
    END IF;
  ELSE
    :NEW.geaendert_am := SYSDATE;
  END IF;
END mdb_mediatabelle_biu;
/
SHOW ERRORS TRIGGER mediadb.mdb_mediatabelle_biu

CREATE OR REPLACE TRIGGER mdb_spalte_bi
  BEFORE INSERT ON mdb_spalte
  FOR EACH ROW
BEGIN
  IF :NEW.spalte_id IS NULL THEN
    :NEW.spalte_id := mdb_spalte_seq.NEXTVAL;
  END IF;
END mdb_spalte_bi;
/
SHOW ERRORS TRIGGER mediadb.mdb_spalte_bi

CREATE OR REPLACE TRIGGER mdb_protokoll_bi
  BEFORE INSERT ON mdb_protokoll
  FOR EACH ROW
BEGIN
  IF :NEW.protokoll_id IS NULL THEN
    :NEW.protokoll_id := mdb_protokoll_seq.NEXTVAL;
  END IF;
END mdb_protokoll_bi;
/
SHOW ERRORS TRIGGER mediadb.mdb_protokoll_bi
