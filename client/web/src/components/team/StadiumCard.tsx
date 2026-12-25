import type { Stadium } from "@/lib/types";
import { Card } from "./Card";
import styles from "./StadiumCard.module.css";

const UNKNOWN = "–";

/** 홈구장. 값은 2015/16 시즌에 맞춰 정리한 것이다 */
export function StadiumCard({
  stadium: { name, capacity, opened_year },
}: {
  stadium: Stadium;
}) {
  return (
    <Card title="경기장" note="2015/16 시즌 기준">
      <dl className={`${styles.facts} tabular`}>
        <div>
          <dt>이름</dt>
          <dd>{name}</dd>
        </div>
        <div>
          <dt>수용 인원</dt>
          <dd>{capacity?.toLocaleString("en-US") ?? UNKNOWN}</dd>
        </div>
        <div>
          <dt>개장</dt>
          <dd>{opened_year ?? UNKNOWN}</dd>
        </div>
      </dl>
    </Card>
  );
}
