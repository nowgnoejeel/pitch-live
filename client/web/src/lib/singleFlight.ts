// 조회를 한 번에 하나만 돌리되, 도는 중에 들어온 요청은 버리지 않고 끝난 뒤 한 번 더 돌린다.
// (예: SSE가 타임아웃 뒤 늦게 열려 재조회를 요청했는데 첫 조회가 아직 진행 중인 경우)

export class SingleFlight {
  private running = false;
  private next: (() => Promise<unknown>) | null = null;

  /** 조회가 진행 중인가 */
  get busy(): boolean {
    return this.running;
  }

  /**
   * 쉬고 있으면 바로 run을 시작한다. 진행 중이면 마지막으로 요청한 run 하나만
   * 기억했다가, 지금 조회가 끝나면(성공·실패 모두) 한 번 더 돌린다.
   */
  request(run: () => Promise<unknown>): void {
    if (this.running) {
      this.next = run;
      return;
    }
    this.running = true;
    run()
      .catch(() => undefined)
      .finally(() => {
        this.running = false;
        const again = this.next;
        this.next = null;
        if (again) this.request(again);
      });
  }
}
