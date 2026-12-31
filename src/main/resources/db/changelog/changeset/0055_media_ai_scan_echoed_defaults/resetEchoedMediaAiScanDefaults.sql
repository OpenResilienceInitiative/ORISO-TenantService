UPDATE tenant_permission_policy
SET policies = JSON_REMOVE(policies, '$.featureMediaAiScanAnonymousChatsEnabled')
WHERE JSON_VALID(policies)
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.value')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.mode')) = 'SUGGESTED'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanAnonymousChatsEnabled.value')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanAnonymousChatsEnabled.mode')) = 'SUGGESTED';

UPDATE tenant_permission_policy
SET policies = JSON_REMOVE(policies, '$.featureMediaAiScanOneOnOneChatsEnabled')
WHERE JSON_VALID(policies)
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.value')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.mode')) = 'SUGGESTED'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanOneOnOneChatsEnabled.value')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanOneOnOneChatsEnabled.mode')) = 'SUGGESTED';

UPDATE tenant_permission_policy
SET policies = JSON_REMOVE(policies, '$.featureMediaAiScanGroupChatsEnabled')
WHERE JSON_VALID(policies)
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.value')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.mode')) = 'SUGGESTED'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanGroupChatsEnabled.value')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanGroupChatsEnabled.mode')) = 'SUGGESTED';

UPDATE tenant_permission_policy
SET policies = JSON_REMOVE(policies, '$.featureMediaAiScanSupervisionChatsEnabled')
WHERE JSON_VALID(policies)
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.value')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.mode')) = 'SUGGESTED'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanSupervisionChatsEnabled.value')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanSupervisionChatsEnabled.mode')) = 'SUGGESTED';

UPDATE tenant_permission_policy
SET policies = JSON_REMOVE(policies, '$.featureMediaAiScanTeamDiscussionsEnabled')
WHERE JSON_VALID(policies)
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.value')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.mode')) = 'SUGGESTED'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanTeamDiscussionsEnabled.value')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanTeamDiscussionsEnabled.mode')) = 'SUGGESTED';

UPDATE tenant_permission_policy
SET policies = JSON_REMOVE(policies, '$.featureMediaAiScanEnabled')
WHERE JSON_VALID(policies)
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.value')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(policies, '$.featureMediaAiScanEnabled.mode')) = 'SUGGESTED';

UPDATE tenant
SET settings = JSON_SET(settings, '$.featureMediaAiScanAnonymousChatsEnabled', false)
WHERE JSON_VALID(settings)
  AND JSON_UNQUOTE(JSON_EXTRACT(settings, '$.featureMediaAiScanEnabled')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(settings, '$.featureMediaAiScanAnonymousChatsEnabled')) = 'true';

UPDATE tenant
SET settings = JSON_SET(settings, '$.featureMediaAiScanOneOnOneChatsEnabled', false)
WHERE JSON_VALID(settings)
  AND JSON_UNQUOTE(JSON_EXTRACT(settings, '$.featureMediaAiScanEnabled')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(settings, '$.featureMediaAiScanOneOnOneChatsEnabled')) = 'true';

UPDATE tenant
SET settings = JSON_SET(settings, '$.featureMediaAiScanGroupChatsEnabled', false)
WHERE JSON_VALID(settings)
  AND JSON_UNQUOTE(JSON_EXTRACT(settings, '$.featureMediaAiScanEnabled')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(settings, '$.featureMediaAiScanGroupChatsEnabled')) = 'true';

UPDATE tenant
SET settings = JSON_SET(settings, '$.featureMediaAiScanSupervisionChatsEnabled', false)
WHERE JSON_VALID(settings)
  AND JSON_UNQUOTE(JSON_EXTRACT(settings, '$.featureMediaAiScanEnabled')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(settings, '$.featureMediaAiScanSupervisionChatsEnabled')) = 'true';

UPDATE tenant
SET settings = JSON_SET(settings, '$.featureMediaAiScanTeamDiscussionsEnabled', false)
WHERE JSON_VALID(settings)
  AND JSON_UNQUOTE(JSON_EXTRACT(settings, '$.featureMediaAiScanEnabled')) = 'true'
  AND JSON_UNQUOTE(JSON_EXTRACT(settings, '$.featureMediaAiScanTeamDiscussionsEnabled')) = 'true';

UPDATE tenant
SET settings = JSON_SET(settings, '$.featureMediaAiScanEnabled', false)
WHERE JSON_VALID(settings)
  AND JSON_UNQUOTE(JSON_EXTRACT(settings, '$.featureMediaAiScanEnabled')) = 'true';
