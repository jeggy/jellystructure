import type { Page } from "@playwright/test";

// DEB-11936 (CLAUDE.md: a change to what the screen draws is proven by reading the pixels it draws) — the RGB the page really paints at a CSS pixel, read from a screenshot
// of a 1 x 1 clip and decoded by the browser itself in a blank tab (no PNG library).
export async function paintedAt(page: Page, x: number, y: number): Promise<[number, number, number]> {
  const png = await page.screenshot({ clip: { x: Math.round(x), y: Math.round(y), width: 1, height: 1 } });
  const tab = await page.context().newPage();
  try {
    return await tab.evaluate(async (b64: string) => {
      const bitmap = await createImageBitmap(await (await fetch("data:image/png;base64," + b64)).blob());
      const canvas = document.createElement("canvas"); canvas.width = 1; canvas.height = 1;
      const context = canvas.getContext("2d")!; context.drawImage(bitmap, 0, 0);
      const d = context.getImageData(0, 0, 1, 1).data; return [d[0], d[1], d[2]] as [number, number, number];
    }, png.toString("base64"));
  } finally { await tab.close(); }
}
