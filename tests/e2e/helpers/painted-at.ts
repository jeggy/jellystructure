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

/**
 * DEB-11794 (FR-6) — the RGB the page really paints along one row of CSS pixels, [width] of them from x, read the same way as [paintedAt]: a 1-pixel-tall screenshot clip
 * decoded by the browser in a blank tab. Counting the runs along a row is how a mark made of chevrons is counted from what is drawn.
 */
export async function paintedRow(page: Page, x: number, y: number, width: number): Promise<[number, number, number][]> {
  const png = await page.screenshot({ clip: { x: Math.round(x), y: Math.round(y), width: Math.round(width), height: 1 } });
  const tab = await page.context().newPage();
  try {
    return await tab.evaluate(async ([b64, w]: [string, number]) => {
      const bitmap = await createImageBitmap(await (await fetch("data:image/png;base64," + b64)).blob());
      const canvas = document.createElement("canvas"); canvas.width = bitmap.width; canvas.height = 1;
      const context = canvas.getContext("2d")!; context.drawImage(bitmap, 0, 0);
      const d = context.getImageData(0, 0, bitmap.width, 1).data;
      const out: [number, number, number][] = [];
      for (let i = 0; i < Math.min(bitmap.width, w); i++) out.push([d[i * 4], d[i * 4 + 1], d[i * 4 + 2]]);
      return out;
    }, [png.toString("base64"), Math.round(width)] as [string, number]);
  } finally { await tab.close(); }
}
