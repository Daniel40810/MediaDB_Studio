-- ===========================================================================
-- MEDIADB - Stufe A2 / 30: Sequenzen des Tabellen-Generators
-- ===========================================================================

PROMPT
PROMPT === 30 MEDIADB: Sequenzen (Generator) ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE SEQUENCE mdb_mediatabelle_seq START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE SEQUENCE mdb_spalte_seq       START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE SEQUENCE mdb_protokoll_seq    START WITH 1 INCREMENT BY 1 NOCACHE;
