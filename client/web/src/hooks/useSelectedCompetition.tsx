"use client";

import {
  createContext,
  useContext,
  useEffect,
  useState,
  type ReactNode,
} from "react";

const Selected = createContext<number | undefined>(undefined);
const Select = createContext<(id: number | undefined) => void>(() => {});

/** 화면이 알려 준 대회를 왼쪽 대회 목록에 전한다(주소로는 경기의 대회를 알 수 없다). */
export function SelectedCompetitionProvider({
  children,
}: {
  children: ReactNode;
}) {
  const [id, setId] = useState<number | undefined>(undefined);
  return (
    <Select value={setId}>
      <Selected value={id}>{children}</Selected>
    </Select>
  );
}

export function useSelectedCompetition(): number | undefined {
  return useContext(Selected);
}

/** 이 화면이 떠 있는 동안 대회 목록에 표시할 대회 */
export function useSelectCompetition(id: number | undefined): void {
  const select = useContext(Select);
  useEffect(() => {
    select(id);
    return () => select(undefined);
  }, [select, id]);
}
