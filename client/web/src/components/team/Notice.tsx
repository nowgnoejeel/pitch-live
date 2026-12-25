import card from "../card.module.css";

/** 탭 전체를 대신하는 안내. text가 없으면 조회 중이거나 실패했다는 안내다. name은 조사까지 적는다 */
export function Notice(
  props: { text: string } | { failed: boolean; name: string },
) {
  return (
    <div className={card.card}>
      <p className={card.empty}>
        {"text" in props ? props.text : loadText(props.failed, props.name)}
      </p>
    </div>
  );
}

export function loadText(failed: boolean, name: string): string {
  return failed
    ? `${name} 불러오지 못했습니다. 잠시 후 다시 시도합니다.`
    : "불러오는 중…";
}
