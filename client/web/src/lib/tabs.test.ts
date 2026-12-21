import { describe, expect, test } from "vitest";
import { tabKeyTarget } from "@/lib/tabs";

describe("tabs", () => {
  test("arrowKeysWrapAndHomeEndJump", () => {
    expect(tabKeyTarget(0, "ArrowRight", 3)).toBe(1);
    expect(tabKeyTarget(2, "ArrowRight", 3)).toBe(0);
    expect(tabKeyTarget(0, "ArrowLeft", 3)).toBe(2);
    expect(tabKeyTarget(1, "Home", 3)).toBe(0);
    expect(tabKeyTarget(0, "End", 3)).toBe(2);
    expect(tabKeyTarget(1, "Enter", 3)).toBeNull();
  });
});
