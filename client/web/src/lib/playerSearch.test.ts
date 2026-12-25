import { expect, test } from "vitest";
import { searchTerm } from "@/lib/playerSearch";

test("searchTerm은 앞뒤 공백을 떼고, 두 글자가 안 되면 찾지 않는다", () => {
  expect(searchTerm(" su ")).toBe("su");
  expect(searchTerm("luis suarez")).toBe("luis suarez");
  expect(searchTerm("s")).toBeNull();
  expect(searchTerm("  ")).toBeNull();
  expect(searchTerm("")).toBeNull();
});

test("searchTerm은 api와 같이 공백을 뺀 글자를 센다", () => {
  expect(searchTerm("a b")).toBe("a b");
  // 분해된 글자는 합쳐서 센다(발음 기호가 붙은 한 글자)
  expect(searchTerm("a\u0301")).toBeNull();
});
