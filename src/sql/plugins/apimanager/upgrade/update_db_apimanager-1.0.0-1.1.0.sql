-- liquibase formatted sql
-- changeset apimanager:update_db_apimanager-1.0.0-1.1.0.sql
-- preconditions onFail:MARK_RAN onError:WARN
-- precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.columns WHERE table_name = 'apimanager_resource' AND column_name = 'priority' AND table_schema = DATABASE()

-- Order of the gateway routes (LUT-36108, G8): null = order computed from the matcher, otherwise the value set on the route order page
ALTER TABLE apimanager_resource ADD COLUMN priority int NULL;
