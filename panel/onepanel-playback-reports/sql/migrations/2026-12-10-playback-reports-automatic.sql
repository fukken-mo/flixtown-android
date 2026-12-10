-- Automatic reports from the TV app (3.8.29+). Additive only: two new columns with defaults; existing rows
-- become customer reports. Run once after 2026-10-18-playback-reports.sql. Safe to re-run (MySQL 8 and MariaDB).
SET @flix_has_source=(SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='tv_playback_reports' AND COLUMN_NAME='source');
SET @flix_sql=IF(@flix_has_source=0,
  'ALTER TABLE tv_playback_reports ADD COLUMN source VARCHAR(12) NOT NULL DEFAULT ''customer'' AFTER issue, ADD COLUMN details VARCHAR(1000) NOT NULL DEFAULT '''' AFTER error_code',
  'SELECT 1');
PREPARE flix_stmt FROM @flix_sql;
EXECUTE flix_stmt;
DEALLOCATE PREPARE flix_stmt;
