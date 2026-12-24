-- ===========================================================================
-- MEDIADB - Stufe A1 / 21: Sequenzen
-- Schluessel kommen aus Sequenz und Trigger (23_trigger.sql), nicht aus
-- IDENTITY-Spalten.
-- ===========================================================================

PROMPT
PROMPT === 21 MEDIADB: Sequenzen ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE SEQUENCE mdb_quelle_seq START WITH 1 INCREMENT BY 1 NOCACHE;
