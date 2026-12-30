-- Names shown to other players: first name and initial of the last name, never the e-mail address
-- (loi 2004-63 art. 11 ; RGPD art. 5.1.c). Same rule as com.pif.api.privacy.PublicName, applied to the names
-- already recorded in rooms, room events and challenge rankings.

CREATE FUNCTION platform.public_name(first_name text, last_name text) RETURNS text
LANGUAGE sql IMMUTABLE AS $$
  SELECT CASE
    WHEN btrim(coalesce(first_name, '')) = '' AND btrim(coalesce(last_name, '')) = '' THEN 'Joueur'
    WHEN btrim(coalesce(first_name, '')) = '' THEN upper(left(btrim(last_name), 1)) || '.'
    WHEN btrim(coalesce(last_name, '')) = '' THEN left(btrim(first_name), 40)
    ELSE left(btrim(first_name), 40) || ' ' || upper(left(btrim(last_name), 1)) || '.'
  END
$$;

UPDATE platform.market_room_members m SET display_name = platform.public_name(u.first_name, u.last_name)
FROM platform.users u WHERE u.id = m.user_id;

UPDATE platform.market_room_events e
SET payload_json = jsonb_set(e.payload_json, '{displayName}', to_jsonb(platform.public_name(u.first_name, u.last_name)))
FROM platform.users u WHERE u.id = e.actor_user_id AND e.payload_json ? 'displayName';

UPDATE platform.platform_challenge_entries c SET display_name = platform.public_name(u.first_name, u.last_name)
FROM platform.users u WHERE u.id::text = c.user_id;
