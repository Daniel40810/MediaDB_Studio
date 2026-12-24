-- ===========================================================================
-- MEDIADB - Stufe A3 / 42: Trigger des Ladeprotokolls
-- ===========================================================================

PROMPT
PROMPT === 42 MEDIADB: Trigger (Lader) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE TRIGGER mdb_ladelauf_bi
  BEFORE INSERT ON mdb_ladelauf
  FOR EACH ROW
BEGIN
  IF :NEW.lauf_id IS NULL THEN
    :NEW.lauf_id := mdb_ladelauf_seq.NEXTVAL;
  END IF;
END mdb_ladelauf_bi;
/
SHOW ERRORS TRIGGER mediadb.mdb_ladelauf_bi

CREATE OR REPLACE TRIGGER mdb_ladezeile_bi
  BEFORE INSERT ON mdb_ladezeile
  FOR EACH ROW
BEGIN
  IF :NEW.zeile_id IS NULL THEN
    :NEW.zeile_id := mdb_ladezeile_seq.NEXTVAL;
  END IF;
END mdb_ladezeile_bi;
/
SHOW ERRORS TRIGGER mediadb.mdb_ladezeile_bi
