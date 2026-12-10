CREATE SEQUENCE IF NOT EXISTS sequence_session_policy_change
INCREMENT BY 1
MINVALUE = 1
NOMAXVALUE
START WITH 1
CACHE 0;

CREATE TABLE IF NOT EXISTS session_policy_change (
  id BIGINT NOT NULL,
  user_type VARCHAR(32) NOT NULL,
  setting VARCHAR(64) NOT NULL,
  old_value VARCHAR(32) NULL,
  new_value VARCHAR(32) NOT NULL,
  changed_by_name VARCHAR(255) NULL,
  changed_by_id VARCHAR(255) NULL,
  effective_from DATETIME(3) NOT NULL,
  PRIMARY KEY (id),
  INDEX idx_session_policy_change_effective_from (effective_from)
);
