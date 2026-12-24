import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";
import { LatestLoader } from "@/lib/latestLoader";

/** 직접 끝낼 수 있는 조회. signal을 무시하므로 취소돼도 결과가 온다 */
function manual() {
  let resolve!: (data: string) => void;
  let reject!: (e: unknown) => void;
  let signal: AbortSignal | undefined;
  const promise = new Promise<string>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return {
    load: vi.fn((s: AbortSignal) => {
      signal = s;
      return promise;
    }),
    resolve,
    reject,
    aborted: () => signal?.aborted,
  };
}

describe("LatestLoader", () => {
  let log: string[];
  let loader: LatestLoader<string>;
  const flush = () => vi.advanceTimersByTimeAsync(0);

  beforeEach(() => {
    vi.useFakeTimers();
    log = [];
    loader = new LatestLoader<string>({
      loaded: (key, data) => log.push(`${key}=${data}`),
      failed: (key) => log.push(`${key} 실패`),
      settled: () => log.push("끝"),
    });
  });
  afterEach(() => vi.useRealTimers());

  test("reportsLoadedThenSettled", async () => {
    loader.request("a", async () => "1");
    expect(loader.busy).toBe(true);
    await flush();
    expect(log).toEqual(["a=1", "끝"]);
    expect(loader.busy).toBe(false);
  });

  test("newKeyAbortsAndStartsAtOnce", () => {
    const a = manual();
    const b = manual();
    loader.request("a", a.load);
    loader.request("b", b.load);
    expect(a.aborted()).toBe(true);
    expect(b.load).toHaveBeenCalledTimes(1);
    expect(b.aborted()).toBe(false);
  });

  test("lateResultOfOldKeyIsDropped", async () => {
    const a = manual();
    const b = manual();
    const c = manual();
    loader.request("a", a.load);
    loader.request("b", b.load);
    loader.request("c", c.load);
    a.resolve("늦음");
    b.reject(new Error("늦은 실패"));
    await flush();
    expect(log).toEqual([]);
    expect(loader.busy).toBe(true);
    c.resolve("3");
    await flush();
    expect(log).toEqual(["c=3", "끝"]);
  });

  test("goingBackToFirstKeyDropsItsOldResult", async () => {
    const old = manual();
    const again = manual();
    loader.request("a", old.load);
    loader.request("b", manual().load);
    loader.request("a", again.load);
    old.resolve("예전");
    await flush();
    expect(log).toEqual([]);
    again.resolve("새");
    await flush();
    expect(log).toEqual(["a=새", "끝"]);
  });

  test.each([true, false])(
    "sameKeyRunsOnceMoreAfterwards (첫 조회 성공 %s)",
    async (success) => {
      const first = manual();
      const skipped = manual();
      const last = manual();
      loader.request("a", first.load);
      loader.request("a", skipped.load);
      loader.request("a", last.load);
      expect(first.aborted()).toBe(false);
      expect(last.load).not.toHaveBeenCalled();
      if (success) first.resolve("1");
      else first.reject(new Error("x"));
      await flush();
      expect(skipped.load).not.toHaveBeenCalled();
      expect(last.load).toHaveBeenCalledTimes(1);
      last.resolve("2");
      await flush();
      expect(log).toEqual([success ? "a=1" : "a 실패", "끝", "a=2", "끝"]);
      expect(loader.busy).toBe(false);
    },
  );

  test("timeoutFails", async () => {
    const a = manual();
    loader.request("a", a.load);
    await vi.advanceTimersByTimeAsync(9_999);
    expect(log).toEqual([]);
    await vi.advanceTimersByTimeAsync(1);
    expect(a.aborted()).toBe(true);
    expect(log).toEqual(["a 실패", "끝"]);
    a.resolve("늦음");
    loader.request("a", async () => "2");
    await flush();
    expect(log).toEqual(["a 실패", "끝", "a=2", "끝"]);
  });

  test("cancelReportsNothing", async () => {
    const a = manual();
    loader.request("a", a.load);
    loader.request("a", async () => "예약");
    loader.cancel();
    expect(a.aborted()).toBe(true);
    expect(loader.busy).toBe(false);
    a.resolve("늦음");
    await vi.advanceTimersByTimeAsync(20_000);
    expect(log).toEqual([]);
    loader.request("a", async () => "2");
    await flush();
    expect(log).toEqual(["a=2", "끝"]);
  });
});
