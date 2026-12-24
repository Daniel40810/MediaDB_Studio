-- ===========================================================================
-- MEDIADB - Stufe A3 / 40: Sequenzen des Laders
-- ===========================================================================

PROMPT
PROMPT === 40 MEDIADB: Sequenzen (Lader) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE SEQUENCE mdb_ladelauf_seq  START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE SEQUENCE mdb_ladezeile_seq START WITH 1 INCREMENT BY 1 CACHE 100;
