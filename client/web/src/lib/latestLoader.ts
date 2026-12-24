// 대상이 바뀌는 조회. 지금 대상의 결과만 알린다.

interface Flight<T> {
  key: string;
  abort: AbortController;
  timer: ReturnType<typeof setTimeout>;
  /** 조회 중에 같은 대상으로 들어온 마지막 요청 */
  again: ((signal: AbortSignal) => Promise<T>) | null;
}

/**
 * 한 번에 한 대상만 조회한다. 대상(key)이 바뀌면 앞 조회를 취소하고 바로 시작하며,
 * 앞 조회의 결과는 늦게 와도 알리지 않는다. 같은 대상의 요청은 지금 조회가 끝난 뒤
 * 한 번만 더 돌린다(예: 조회 중에 SSE가 다시 열린 경우). timeoutMs가 지나면 실패로 본다.
 */
export class LatestLoader<T> {
  private flight: Flight<T> | null = null;

  constructor(
    private readonly on: {
      loaded(key: string, data: T): void;
      failed(key: string): void;
      /** loaded나 failed 바로 뒤. 취소된 조회에는 부르지 않는다 */
      settled(): void;
    },
    private readonly timeoutMs = 10_000,
  ) {}

  /** 조회가 진행 중인가 */
  get busy(): boolean {
    return this.flight !== null;
  }

  request(key: string, load: (signal: AbortSignal) => Promise<T>): void {
    if (this.flight?.key === key) {
      this.flight.again = load;
      return;
    }
    this.cancel();
    const abort = new AbortController();
    const flight: Flight<T> = {
      key,
      abort,
      timer: setTimeout(() => {
        abort.abort();
        this.settle(flight, () => this.on.failed(key));
      }, this.timeoutMs),
      again: null,
    };
    this.flight = flight;
    load(abort.signal).then(
      (data) => this.settle(flight, () => this.on.loaded(key, data)),
      () => this.settle(flight, () => this.on.failed(key)),
    );
  }

  /** 화면을 떠날 때. 결과를 알리지 않으며, 뒤에 다시 request할 수 있다 */
  cancel(): void {
    if (!this.flight) return;
    clearTimeout(this.flight.timer);
    this.flight.abort.abort();
    this.flight = null;
  }

  private settle(flight: Flight<T>, report: () => void): void {
    if (this.flight !== flight) return; // 취소됐거나 시간이 지나 이미 끝난 조회
    clearTimeout(flight.timer);
    this.flight = null;
    report();
    this.on.settled();
    if (flight.again) this.request(flight.key, flight.again);
  }
}
