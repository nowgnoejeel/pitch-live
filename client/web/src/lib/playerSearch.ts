// 선수 검색어. React와 무관한 순수 함수.

const MIN_LETTERS = 2;

/** 조회할 검색어. 공백을 뺀 글자가 두 자가 안 되면 null(api도 400으로 거절한다) */
export function searchTerm(input: string): string | null {
  const term = input.normalize("NFC").trim();
  return term.replace(/\s/g, "").length < MIN_LETTERS ? null : term;
}
