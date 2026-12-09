\set ON_ERROR_STOP on
SELECT format('CREATE ROLE launch_backup LOGIN PASSWORD %L', :'backup_password') WHERE NOT EXISTS(SELECT FROM pg_roles WHERE rolname='launch_backup') \gexec
SELECT format('CREATE ROLE launch_monitor LOGIN PASSWORD %L', :'monitor_password') WHERE NOT EXISTS(SELECT FROM pg_roles WHERE rolname='launch_monitor') \gexec
ALTER ROLE launch_backup NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;
ALTER ROLE launch_monitor NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;
GRANT pg_read_all_data TO launch_backup;
GRANT pg_monitor TO launch_monitor;
GRANT CONNECT ON DATABASE :"DBNAME" TO launch_backup, launch_monitor;
GRANT USAGE ON SCHEMA public TO launch_monitor;
GRANT SELECT ON project,refund,settlement TO launch_monitor;
CREATE EXTENSION IF NOT EXISTS pg_stat_statements;
