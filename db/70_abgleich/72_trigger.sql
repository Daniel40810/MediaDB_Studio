-- ===========================================================================
-- MEDIADB - Stufe F1 / 72: Trigger des Abgleichs (Schluessel aus den Sequenzen)
-- ===========================================================================
PROMPT
PROMPT === 72 MEDIADB: Trigger (Abgleich) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE TRIGGER mdb_abgleichlauf_bi
  BEFORE INSERT ON mdb_abgleichlauf
  FOR EACH ROW
BEGIN
  IF :NEW.abgleich_id IS NULL THEN
    :NEW.abgleich_id := mdb_abgleichlauf_seq.NEXTVAL;
  END IF;
  IF :NEW.benutzer IS NULL THEN
    :NEW.benutzer := SYS_CONTEXT('USERENV', 'SESSION_USER');
  END IF;
END mdb_abgleichlauf_bi;
/
SHOW ERRORS TRIGGER mediadb.mdb_abgleichlauf_bi

CREATE OR REPLACE TRIGGER mdb_abgleich_zeile_bi
  BEFORE INSERT ON mdb_abgleich_zeile
  FOR EACH ROW
BEGIN
  IF :NEW.zeile_id IS NULL THEN
    :NEW.zeile_id := mdb_abgleich_zeile_seq.NEXTVAL;
  END IF;
END mdb_abgleich_zeile_bi;
/
SHOW ERRORS TRIGGER mediadb.mdb_abgleich_zeile_bi
