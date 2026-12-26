# The TV guide: a programme whose title does not fit still shows what it is

Task: DEB-10679

## Scope

Touches `:ravilo-ui` only, `LiveTvGuideScreen.kt`. No wire change, no migration, no new string. Found on `lab-tv` in the
Android TV UI/UX pass (DEB-10662): programmes of 10 to 12 minutes drew as cells with no text, a whole channel row of blank
boxes, and a focused one was only an outline.

**Supersedes** the guide's old rule (a code comment, "too many '…' shown") that a cell narrower than 56 dp shows no text at
all. Owner-visible reading of that rule: it traded a 2–3 letter fragment for nothing, which leaves the viewer unable to tell
the cell from its neighbour.

### FR-1 — A cell always shows as much of its title as fits

Whatever its width, a programme cell draws its title on one line, cut with an ellipsis. The time range still drops below
110 dp. A cell narrower than its padding draws the title with no side padding rather than none.

### FR-2 — The focused programme is named above the grid

While a programme cell has focus, the guide's heading row shows that programme's title and time range after the heading
("Guide"), in one line cut with an ellipsis. It is cleared when focus leaves the cells. The row's height does not change.

## Acceptance

1. **FR-1:** `GuideNarrowCellTitleTest` (`:ravilo-ui:desktopTest`): the cell text policy returns a visible title for a
   10-minute cell and a 3-minute cell.
2. **FR-2:** `guideFocusedLine` formats title and time range (same test class).
3. The look on a TV goes to the QA row (`lab-tv`).
