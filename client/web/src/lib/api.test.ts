import { expect, test } from "vitest";
import { resolveApiBaseUrl } from "@/lib/api";

test.each([
  ["https://api.example.com", "http://localhost:3000", "https://api.example.com"],
  [undefined, "http://localhost:3000", "http://localhost:8080"],
  ["", "http://localhost:3000", "http://localhost:8080"],
  [undefined, "https://localhost:8443", "/api"],
  [undefined, "https://live.example.com", "/api"],
  [undefined, undefined, "/api"],
])("resolveApiBaseUrl(%s, %s) → %s", (configured, origin, expected) => {
  expect(resolveApiBaseUrl(configured, origin)).toBe(expected);
});
