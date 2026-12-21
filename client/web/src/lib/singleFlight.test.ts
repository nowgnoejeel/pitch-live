import { describe, expect, test } from "vitest";
import { SingleFlight } from "@/lib/singleFlight";

function deferred() {
  let resolve!: () => void;
  let reject!: (e: unknown) => void;
  const promise = new Promise<void>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

const flush = () => new Promise((r) => setTimeout(r, 0));

describe("SingleFlight", () => {
  test("requestDuringFlightRunsOnceMoreAfterwards", async () => {
    // 늦게 열린 SSE의 재조회 요청이 진행 중 조회에 묻히면 안 된다
    const f = new SingleFlight();
    const first = deferred();
    const calls: string[] = [];
    f.request(() => {
      calls.push("a");
      return first.promise;
    });
    expect(f.busy).toBe(true);
    f.request(() => {
      calls.push("b");
      return Promise.resolve();
    });
    f.request(() => {
      calls.push("c"); // 마지막으로 요청한 것 하나만 다시 돈다
      return Promise.resolve();
    });
    expect(calls).toEqual(["a"]);
    first.resolve();
    await flush();
    expect(calls).toEqual(["a", "c"]);
    await flush();
    expect(f.busy).toBe(false);
  });

  test("rerunsAfterFailureToo", async () => {
    const f = new SingleFlight();
    const first = deferred();
    const calls: string[] = [];
    f.request(() => {
      calls.push("a");
      return first.promise;
    });
    f.request(() => {
      calls.push("b");
      return Promise.resolve();
    });
    first.reject(new Error("x"));
    await flush();
    expect(calls).toEqual(["a", "b"]);
  });

  test("idleRequestRunsImmediately", async () => {
    const f = new SingleFlight();
    let n = 0;
    f.request(async () => {
      n++;
    });
    expect(n).toBe(1);
    await flush();
    f.request(async () => {
      n++;
    });
    expect(n).toBe(2);
  });
});
