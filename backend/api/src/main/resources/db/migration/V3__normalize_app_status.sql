-- V3: Store status as the AppStatus enum name and enforce the allowed values.
-- Soft-deleted rows are removed: deleting an app now deletes its row and frees the subdomain.
DELETE FROM apps WHERE status = 'DELETED';

UPDATE apps SET status = CASE status
    WHEN 'deploying' THEN 'DEPLOYING'
    WHEN 'PENDING'   THEN 'DEPLOYING'
    WHEN 'running'   THEN 'RUNNING'
    WHEN 'DEPLOYED'  THEN 'RUNNING'
    WHEN 'stopped'   THEN 'STOPPED'
    WHEN 'failed'    THEN 'FAILED'
    ELSE status
END;

UPDATE apps SET status = 'FAILED'
WHERE status NOT IN ('DEPLOYING', 'RUNNING', 'STOPPED', 'FAILED');

ALTER TABLE apps ALTER COLUMN status SET DEFAULT 'DEPLOYING';
ALTER TABLE apps ADD CONSTRAINT chk_apps_status
    CHECK (status IN ('DEPLOYING', 'RUNNING', 'STOPPED', 'FAILED'));

COMMENT ON COLUMN apps.status IS 'AppStatus enum: DEPLOYING, RUNNING, STOPPED, FAILED';
