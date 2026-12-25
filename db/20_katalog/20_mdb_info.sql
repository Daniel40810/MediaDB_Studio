-- ===========================================================================
-- MEDIADB - Stufe A1 / 20: Paket MDB_INFO, die Selbstauskunft des Schemas
--
--   SELECT mdb_info.version FROM dual;      -- 0.4.1
--
-- Version, Stufe und Teilstufe des Schemas. MediaDB_Studio vergleicht die
-- Version beim Verbinden mit der, die es erwartet.
-- AUTHID DEFINER. Wirft nicht.
-- ===========================================================================

PROMPT
PROMPT === 20 MEDIADB: Paket MDB_INFO ===

ALTER SESSION SET CURRENT_SCHEMA = MEDIADB;

CREATE OR REPLACE PACKAGE mdb_info AUTHID DEFINER AS
  -- Selbstauskunft des Schemas MEDIADB
  c_version   CONSTANT VARCHAR2(20) := '0.4.1';
  c_stufe     CONSTANT VARCHAR2(5)  := 'A';
  c_teilstufe CONSTANT VARCHAR2(5)  := 'C3';
  c_stand     CONSTANT VARCHAR2(20) := 'C3-1';

  -- Version des Schemas, z. B. 0.4.1
  FUNCTION version RETURN VARCHAR2;

  -- Stufe laut Stufenplan (docs/KONZEPT.md), z. B. A
  FUNCTION stufe RETURN VARCHAR2;

  -- Teilstufe, z. B. A3
  FUNCTION teilstufe RETURN VARCHAR2;

  -- Stand der Skripte, aus denen das Schema installiert wurde, z. B. A3-1.
  -- Aendert sich mit jeder Lieferung, auch wenn die Version bleibt. Die
  -- Pruefklassen erkennen daran eine Datenbank, die aelter ist als die Skripte.
  FUNCTION stand RETURN VARCHAR2;
END mdb_info;
/
SHOW ERRORS PACKAGE mediadb.mdb_info

CREATE OR REPLACE PACKAGE BODY mdb_info AS

  FUNCTION version RETURN VARCHAR2 IS
  BEGIN
    RETURN c_version;
  END version;

  FUNCTION stufe RETURN VARCHAR2 IS
  BEGIN
    RETURN c_stufe;
  END stufe;

  FUNCTION teilstufe RETURN VARCHAR2 IS
  BEGIN
    RETURN c_teilstufe;
  END teilstufe;

  FUNCTION stand RETURN VARCHAR2 IS
  BEGIN
    RETURN c_stand;
  END stand;

END mdb_info;
/
SHOW ERRORS PACKAGE BODY mediadb.mdb_info
