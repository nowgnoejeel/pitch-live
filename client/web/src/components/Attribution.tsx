import Image from "next/image";
import styles from "./Attribution.module.css";

/** 데이터 출처 표기(D11, StatsBomb Open Data 약관) */
export function Attribution() {
  return (
    <footer className={styles.footer}>
      <span>Data: StatsBomb</span>
      <span className={styles.chip}>
        <Image
          src="/statsbomb-logo.png"
          alt="StatsBomb"
          width={5885}
          height={943}
          className={styles.logo}
          unoptimized
        />
      </span>
    </footer>
  );
}
