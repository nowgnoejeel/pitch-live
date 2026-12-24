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

/** 한국 날짜 하나의 경기(킥오프 순). 날짜는 "YYYY-MM-DD" */
export interface MatchDay {
  date: string;
  today: string;
  /** 경기가 있는 이전·다음 날짜. 없으면 생략된다 */
  previous_date?: string;
  next_date?: string;
  /** date와 앞뒤 이틀 중 경기가 있는 날 */
  match_dates: string[];
  matches: MatchRow[];
}

export interface MatchDetail {
  match: MatchInfo;
  feed?: MatchSnapshot;
  stats?: MatchStats;
}

/** 대회의 시즌 하나. 경기가 없으면 weeks가 비고 current_week가 없다 */
export interface Competition {
  competition_id: number;
  season_id: number;
  competition_name: string;
  season_name: string;
  format: "LEAGUE" | "CUP";
  weeks: number[];
  current_week?: number;
}

export interface SeasonMatches {
  matches: MatchRow[];
}

/** 진행 중인 경기도 현재 점수로 센 순위표 한 줄 */
export interface StandingRow {
  rank: number;
  team_id: number;
  team_name: string;
  played: number;
  won: number;
  drawn: number;
  lost: number;
  goals_for: number;
  goals_against: number;
  goal_difference: number;
  points: number;
  /** 진행 중인 경기 */
  live_match_id?: number;
  /** 진행 중인 경기를 뺀 순위 */
  rank_without_live: number;
}

export interface Standings {
  competition_id: number;
  season_id: number;
  rows: StandingRow[];
}

/** 팀이나 선수가 참가한 시즌 */
export interface SeasonRef {
  competition_id: number;
  competition_name: string;
  season_id: number;
  season_name: string;
}

/** 시즌 명단 한 줄. 기록은 그 팀에서 뛴 것만 센다 */
export interface SquadPlayer {
  player_id: number;
  name: string;
  nickname?: string;
  jersey?: number;
  appearances: number;
  goals: number;
  assists: number;
}

/** 팀 화면. matches와 squad는 selected 시즌의 것이다 */
export interface TeamPage {
  team_id: number;
  team_name: string;
  /** 첫 번째가 처음 열 시즌 */
  seasons: SeasonRef[];
  selected: SeasonRef;
  /** 진행 중 전부, 다음 하나, 최근 다섯. 킥오프 순 */
  matches: MatchRow[];
  /** 등번호순 */
  squad: SquadPlayer[];
}

/** 선수의 기록. 한 경기의 것이거나 여러 경기를 더한 것 */
export interface PlayerRecord {
  appearances: number;
  starts: number;
  minutes: number;
  goals: number;
  assists: number;
  shots: number;
  shots_on_target: number;
  xg: number;
  yellow_cards: number;
  red_cards: number;
}

export interface PlayerTeam {
  team_id: number;
  team_name: string;
  record: PlayerRecord;
}

/** 출전한 경기 하나. team_id는 그 경기에서 뛴 팀 */
export interface PlayerAppearance {
  match: MatchInfo;
  summary?: MatchSummary;
  team_id: number;
  record: PlayerRecord;
}

export interface PlayerSeason {
  season: SeasonRef;
  total: PlayerRecord;
  /** 최근에 뛴 팀이 앞 */
  teams: PlayerTeam[];
  /** 최근에 출전한 다섯 경기, 최근 것부터 */
  recent: PlayerAppearance[];
}

export interface PlayerPage {
  player_id: number;
  name: string;
  nickname?: string;
  /** 첫 번째가 처음 열 시즌. 비어 있지 않다 */
  seasons: PlayerSeason[];
}
