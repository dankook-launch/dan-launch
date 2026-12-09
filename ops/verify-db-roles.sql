\set ON_ERROR_STOP on
DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['member','team_member','project','review','benefit','pledge','pledge_benefit','wallet','request_key','job','refund','settlement','delivery'] LOOP
    IF NOT has_table_privilege('launch_app',t,'UPDATE') THEN RAISE EXCEPTION 'Missing UPDATE: %',t; END IF;
  END LOOP;
  FOREACH t IN ARRAY ARRAY['transfer','email_log','payment','notice','settlement_item','team','reward_batch'] LOOP
    IF has_table_privilege('launch_app',t,'UPDATE') OR has_table_privilege('launch_app',t,'DELETE') THEN RAISE EXCEPTION 'Unexpected mutation privilege: %',t; END IF;
  END LOOP;
  IF NOT has_column_privilege('launch_app','team','team_id','UPDATE') THEN RAISE EXCEPTION 'Missing team row-lock privilege'; END IF;
  IF has_column_privilege('launch_app','team','name','UPDATE') THEN RAISE EXCEPTION 'Unexpected team name UPDATE'; END IF;
  IF NOT has_table_privilege('launch_app','reward_batch','SELECT') OR NOT has_table_privilege('launch_app','reward_batch','INSERT') THEN RAISE EXCEPTION 'Missing reward_batch privileges'; END IF;
  IF NOT has_table_privilege('launch_app','benefit','DELETE') THEN RAISE EXCEPTION 'Missing benefit DELETE'; END IF;
  IF has_table_privilege('launch_app','flyway_schema_history','SELECT') THEN RAISE EXCEPTION 'Flyway metadata exposed'; END IF;
  IF has_schema_privilege('launch_app','public','CREATE') THEN RAISE EXCEPTION 'App can create tables'; END IF;
  IF EXISTS(SELECT FROM pg_roles WHERE rolname IN ('launch_owner','launch_app') AND (rolsuper OR rolcreatedb OR rolcreaterole)) THEN RAISE EXCEPTION 'Elevated role'; END IF;
END $$;
SELECT 'DB role privileges verified' AS result;
