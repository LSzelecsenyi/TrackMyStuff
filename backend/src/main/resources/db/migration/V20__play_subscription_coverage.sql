-- Play subscriptionsv2 startTime and the previous purchase in a replacement chain.
-- Neither value grants access by itself. Coverage is read back from these verified rows.

ALTER TABLE play_subscription
    ADD COLUMN start_time TIMESTAMPTZ,
    ADD COLUMN previous_token_hash VARCHAR(64);
