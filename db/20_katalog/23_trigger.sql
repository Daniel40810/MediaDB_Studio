-- ===========================================================================
-- MEDIADB - Stufe A1 / 23: Trigger
-- ===========================================================================

PROMPT
PROMPT === 23 MEDIADB: Trigger ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE TRIGGER mdb_quelle_biu
  BEFORE INSERT OR UPDATE ON mdb_quelle
  FOR EACH ROW
BEGIN
  IF INSERTING THEN
    IF :NEW.quelle_id IS NULL THEN
      :NEW.quelle_id := mdb_quelle_seq.NEXTVAL;
    END IF;
  ELSE
    :NEW.geaendert_am := SYSDATE;
  END IF;
END mdb_quelle_biu;
/
SHOW ERRORS TRIGGER mediadb.mdb_quelle_biu
