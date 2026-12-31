-- Existing fans must prove mailbox ownership at the next login.
ALTER TABLE users ADD COLUMN email_verified_at timestamptz;
