INSERT INTO session_policy_change (id, user_type, setting, old_value, new_value, changed_by_name, changed_by_id, effective_from)
VALUES (NEXTVAL(sequence_session_policy_change), 'asker', 'inactivityMinutes', NULL, '30', NULL, NULL, UTC_TIMESTAMP(3));

INSERT INTO session_policy_change (id, user_type, setting, old_value, new_value, changed_by_name, changed_by_id, effective_from)
VALUES (NEXTVAL(sequence_session_policy_change), 'asker', 'staySignedInEnabled', NULL, 'false', NULL, NULL, UTC_TIMESTAMP(3));

INSERT INTO session_policy_change (id, user_type, setting, old_value, new_value, changed_by_name, changed_by_id, effective_from)
VALUES (NEXTVAL(sequence_session_policy_change), 'asker', 'staySignedInMaxDays', NULL, '30', NULL, NULL, UTC_TIMESTAMP(3));

INSERT INTO session_policy_change (id, user_type, setting, old_value, new_value, changed_by_name, changed_by_id, effective_from)
VALUES (NEXTVAL(sequence_session_policy_change), 'consultant', 'inactivityMinutes', NULL, '30', NULL, NULL, UTC_TIMESTAMP(3));

INSERT INTO session_policy_change (id, user_type, setting, old_value, new_value, changed_by_name, changed_by_id, effective_from)
VALUES (NEXTVAL(sequence_session_policy_change), 'consultant', 'staySignedInEnabled', NULL, 'false', NULL, NULL, UTC_TIMESTAMP(3));

INSERT INTO session_policy_change (id, user_type, setting, old_value, new_value, changed_by_name, changed_by_id, effective_from)
VALUES (NEXTVAL(sequence_session_policy_change), 'consultant', 'staySignedInMaxDays', NULL, '30', NULL, NULL, UTC_TIMESTAMP(3));
