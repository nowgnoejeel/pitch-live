ALTER TABLE live_match_event ALTER COLUMN formation TYPE integer USING formation::integer;
ALTER TABLE live_lineup
    ALTER COLUMN player_nationality TYPE text USING NULL,
    ALTER COLUMN player_country_of_birth TYPE text USING NULL;
