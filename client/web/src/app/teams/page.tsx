import Link from "next/link";
import styles from "./page.module.css";

/** 팀 첫 화면. 팀 상세(`/teams/{id}`)는 순위표와 경기에서 들어간다. */
export default function TeamsPage() {
  return (
    <div>
      <h1 className={styles.title}>팀</h1>
      <section className={styles.card}>
        <p className={styles.lead}>준비 중입니다</p>
        <p className={styles.guide}>팀은 리그의 순위표에서 볼 수 있습니다.</p>
        <Link href="/competitions" className={styles.button}>
          리그로 가기
        </Link>
      </section>
    </div>
  );
}
