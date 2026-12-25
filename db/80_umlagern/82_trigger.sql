-- ===========================================================================
-- MEDIADB - Stufe F2 / 82: Trigger des Umlagerns (Schluessel aus der Sequenz)
-- ===========================================================================
PROMPT
PROMPT === 82 MEDIADB: Trigger (Umlagern) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE TRIGGER mdb_umlagerung_bi
  BEFORE INSERT ON mdb_umlagerung
  FOR EACH ROW
BEGIN
  IF :NEW.umlagerung_id IS NULL THEN
    :NEW.umlagerung_id := mdb_umlagerung_seq.NEXTVAL;
  END IF;
  IF :NEW.benutzer IS NULL THEN
    :NEW.benutzer := SYS_CONTEXT('USERENV', 'SESSION_USER');
  END IF;
END mdb_umlagerung_bi;
/
SHOW ERRORS TRIGGER mediadb.mdb_umlagerung_bi
