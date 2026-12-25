package com.pitchlive.eventcollector.hudl;

/** Hudl Hasura에 보내는 GraphQL 문서. 필드 이름은 Live API와 같다. */
final class HudlQueries {

    /** 경기 일정. */
    static final String MATCHES = """
            query {
              live_match {
                match_id
                match_name
                match_home_team_id
                match_home_team_name
                match_away_team_id
                match_away_team_name
                match_date
                match_local_kick_off
                match_play_status
                competition_id
                season_id
                round_type_name
                stadium_id
                stadium_name
                match_week
              }
            }
            """;

    /** 한 경기의 라인업. */
    static final String LINEUP = """
            query ($id: Int!) {
              live_lineup(where: {match_id: {_eq: $id}}) {
                team_id
                team_name
                player_id
                player_name
                player_nickname
                lineup_jersey
                player_nationality
                player_date_of_birth
                player_height
              }
            }
            """;

    /** LiveMatchEvent의 필드. */
    private static final String EVENT_FIELDS = """
            fragment EventFields on live_match_event {
              id
              match_id
              period
              index
              minute
              second
              timestamp
              next_period
              name
              type
              outcome
              team_id
              opposition_id
              player_id
              recipient_id
              replacement_id
              card
              body_part
              technique
              position
              goal_for
              goal_against
              xg
              start_x
              start_y
              end_x
              end_y
              end_z
              formation
              lineup
              assist
              recovery_failure
              created_at
            }
            """;

    /** 한 경기의 최신 이벤트 창. */
    static final String EVENTS = """
            subscription ($id: Int!, $n: Int!) {
              live_match_event(where: {match_id: {_eq: $id}}, order_by: {period: desc, index: desc}, limit: $n) {
                ...EventFields
              }
            }
            """ + EVENT_FIELDS;

    /** 한 경기에서 (period, index)가 주어진 값보다 큰 이벤트. */
    static final String EVENTS_AFTER = """
            query ($id: Int!, $period: smallint!, $index: Int!, $n: Int!) {
              live_match_event(
                  where: {match_id: {_eq: $id}, _or: [
                    {period: {_gt: $period}},
                    {period: {_eq: $period}, index: {_gt: $index}}]},
                  order_by: {period: asc, index: asc}, limit: $n) {
                ...EventFields
              }
            }
            """ + EVENT_FIELDS;

    private HudlQueries() {
    }
}
