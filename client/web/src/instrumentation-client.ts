import { navigationStarted } from "@/lib/navigation";

/** Next.js가 화면 이동을 시작할 때 부른다(파일 위치와 이름은 Next.js가 정한다) */
export function onRouterTransitionStart(url: string): void {
  navigationStarted(window.location.href, url);
}
