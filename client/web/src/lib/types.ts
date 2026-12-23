// api가 내려주는 JSON 그대로의 타입(snake_case, null 필드는 응답에서 빠진다 → optional).

export interface MatchInfo {
  match_id: number;
  match_name: string;
  home_team_id: number;
  home_team_name: string;
  away_team_id: number;
  away_team_name: string;
  /** ISO-8601 */
  kickoff_at: string;
  round_type_name?: string;
  stadium_name?: string;
  play_status: string;
  competition_id?: number;
  season_id?: number;
  /** 등록되지 않은 대회면 없다 */
  competition_name?: string;
  match_week?: number;
}

export type MatchStatus = "PRE_MATCH" | "LIVE" | "BREAK" | "FINISHED";

export interface TeamScore {
  team_id: number;
  score: number;
  penalty_score: number;
}

export interface MatchSummary {
  match_id: number;
  status: MatchStatus;
  period: number;
  minute?: number;
  second?: number;
  teams: TeamScore[];
}

export type TimelineKind =
  | "PERIOD_START"
  | "PERIOD_END"
  | "GOAL"
  | "OWN_GOAL"
  | "SHOOTOUT_KICK"
  | "YELLOW_CARD"
  | "SECOND_YELLOW"
  | "RED_CARD"
  | "SUBSTITUTION";

export interface TimelineEntry {
  event_id: string;
  kind: TimelineKind;
  period: number;
  minute?: number;
  second?: number;
  team_id?: number;
  player_id?: number;
  related_player_id?: number;
  penalty?: boolean;
  scored?: boolean;
}

export interface LineupSlot {
  position: string;
  player_id: number;
}

export interface SubstitutionRecord {
  period: number;
  minute?: number;
  player_off_id: number;
  player_on_id?: number;
}

export interface TeamLineup {
  team_id: number;
  formation?: string;
  starting_xi: LineupSlot[];
  /** 교체와 전술 변경을 반영한 지금 자리 */
  on_pitch: LineupSlot[];
  substitutions: SubstitutionRecord[];
}

export interface LineupPlayer {
  team_id: number;
  team_name: string;
  player_id: number;
  player_name: string;
  player_nickname?: string;
  lineup_jersey?: number;
}

export interface MatchSnapshot {
  match_id: number;
  version: number;
  summary: MatchSummary;
  timeline: TimelineEntry[];
  lineups: TeamLineup[];
  players: LineupPlayer[];
  applied_period: number;
  applied_index: number;
}

export type UpdateKind = "SUMMARY" | "TIMELINE" | "LINEUP";

export interface MatchUpdate {
  match_id: number;
  version: number;
  kind: UpdateKind;
  summary: MatchSummary;
  timeline_entry?: TimelineEntry;
  lineups?: TeamLineup[];
  players?: LineupPlayer[];
  event_created_at?: string;
}

export interface TeamStats {
  team_id: number;
  possession?: number;
  xg: number;
  shots: number;
  shots_on_target: number;
  passes: number;
  passes_completed: number;
  pass_accuracy?: number;
  corners: number;
  fouls: number;
  offsides: number;
  yellow_cards: number;
  red_cards: number;
}

export interface MatchStats {
  match_id: number;
  version: number;
  finished: boolean;
  teams: TeamStats[];
  event_created_at?: string;
}

export interface MatchRow {
  match: MatchInfo;
  summary?: MatchSummary;
}

export interface MatchList {
  live: MatchRow[];
  scheduled: MatchRow[];
  finished: MatchRow[];
}

export interface MatchDetail {
  match: MatchInfo;
  feed?: MatchSnapshot;
  stats?: MatchStats;
}
