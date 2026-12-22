ALTER TABLE live_match_event ALTER COLUMN formation TYPE text USING formation::text;
-- 예전 값은 국가 이름이라 id로 바꿀 수 없다
ALTER TABLE live_lineup
    ALTER COLUMN player_nationality TYPE integer USING NULL,
    ALTER COLUMN player_country_of_birth TYPE integer USING NULL;
