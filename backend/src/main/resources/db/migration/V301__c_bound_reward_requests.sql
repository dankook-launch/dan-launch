ALTER TABLE request_key DROP CONSTRAINT ck_request_key_action;
ALTER TABLE request_key ADD CONSTRAINT ck_request_key_action
  CHECK (action IN ('CHARGE','PLEDGE','CANCEL','REWARD_BULK'));
ALTER TABLE request_key ADD COLUMN input_hash VARCHAR(64);
ALTER TABLE request_key ADD COLUMN failure_json JSONB;
ALTER TABLE request_key ADD CONSTRAINT ck_request_key_bound_reward
  CHECK (action <> 'REWARD_BULK' OR (input_hash IS NOT NULL AND input_hash ~ '^[0-9a-f]{64}$'));
