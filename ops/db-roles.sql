-- psql -v owner_password='<owner secret>' -v app_password='<app secret>' -f ops/db-roles.sql
-- DDL 권한이 있는 운영자 계정으로 V1 및 후속 마이그레이션 적용 후 실행한다.
\set ON_ERROR_STOP on
BEGIN;
SELECT format('CREATE ROLE launch_owner LOGIN PASSWORD %L', :'owner_password') WHERE NOT EXISTS(SELECT FROM pg_roles WHERE rolname='launch_owner') \gexec
SELECT format('CREATE ROLE launch_app LOGIN PASSWORD %L', :'app_password') WHERE NOT EXISTS(SELECT FROM pg_roles WHERE rolname='launch_app') \gexec
ALTER ROLE launch_owner NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;
ALTER ROLE launch_app NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;
GRANT CONNECT ON DATABASE :"DBNAME" TO launch_owner,launch_app;
GRANT USAGE,CREATE ON SCHEMA public TO launch_owner;
GRANT USAGE ON SCHEMA public TO launch_app;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
SELECT format('ALTER TABLE public.%I OWNER TO launch_owner',tablename) FROM pg_tables WHERE schemaname='public' \gexec
SELECT format('ALTER VIEW public.%I OWNER TO launch_owner',viewname) FROM pg_views WHERE schemaname='public' \gexec
ALTER FUNCTION public.fn_forbid_modify() OWNER TO launch_owner;
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM launch_app;
GRANT SELECT,INSERT ON member,team,team_member,project,review,notice,benefit,pledge,pledge_benefit,wallet,payment,transfer,request_key,job,refund,settlement,settlement_item,delivery,email_log,reward_batch TO launch_app;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO launch_app;
REVOKE ALL ON flyway_schema_history FROM launch_app;
GRANT UPDATE ON member,team_member,project,review,benefit,pledge,pledge_benefit,wallet,request_key,job,refund,settlement,delivery TO launch_app;
-- PostgreSQL row locks require UPDATE on at least one column. Allow only the team key,
-- not table-wide UPDATE; membership and settlement serialize on this row.
GRANT UPDATE (team_id) ON team TO launch_app;
GRANT DELETE ON benefit TO launch_app;
GRANT USAGE,SELECT ON ALL SEQUENCES IN SCHEMA public TO launch_app;
ALTER DEFAULT PRIVILEGES FOR ROLE launch_owner IN SCHEMA public GRANT SELECT,INSERT ON TABLES TO launch_app;
ALTER DEFAULT PRIVILEGES FOR ROLE launch_owner IN SCHEMA public GRANT USAGE,SELECT ON SEQUENCES TO launch_app;
COMMIT;
