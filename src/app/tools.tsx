import { useState, useEffect, useRef } from "react";
import {
  Star,
  Undo2,
  Redo2,
  Trash2,
  Download,
  Upload,
  RotateCcw,
  Eye,
  Save,
  Share2,
} from "lucide-react";
import { initial, films, draw, encode, type Edit, type Item } from "./media";
export function useUrl(blob?: Blob) {
  const [url, set] = useState("");
  useEffect(() => {
    if (!blob) {
      set("");
      return;
    }
    const u = URL.createObjectURL(blob);
    set(u);
    return () => URL.revokeObjectURL(u);
  }, [blob]);
  return url;
}
export function Adjust({
  edit,
  set,
  only = false,
}: {
  edit: Edit;
  set: (e: Edit) => void;
  only?: boolean;
}) {
  return (
    <>
      {(["Exposure", "Contrast", "Saturation", "Warmth", "Fade"] as const)
        .slice(0, only ? 1 : 5)
        .map((k) => {
          const ev = k === "Exposure";
          return (
            <label key={k}>
              {k} <span>{edit[k]}</span>
              <input
                type="range"
                min={ev ? -2 : k === "Fade" ? 0 : -100}
                max={ev ? 2 : 100}
                step={ev ? 0.1 : 1}
                value={edit[k]}
                onChange={(e) => set({ ...edit, [k]: Number(e.target.value) })}
              />
            </label>
          );
        })}
    </>
  );
}
export function Pose({ id, opacity }: { id: number; opacity: number }) {
  const hand = (i: number) => [59, 47, 34, 24, 14, 4][i],
    feet = [12, 28, 18, 6, 36, -6][Math.floor(id / 36)];
  return (
    <svg
      className="pose"
      viewBox="0 0 100 100"
      stroke="#19d3f3"
      fill="none"
      strokeWidth="1"
      style={{ opacity }}
    >
      <circle cx="50" cy="13" r="7" />
      <path d="M50 20 V55" />
      {[-1, 1].map((s) => {
        const y = hand(s < 0 ? Math.floor(id / 6) % 6 : id % 6);
        return (
          <path
            key={s}
            d={`M50 25 h${s * 11} L${50 + s * 20} ${(y + 31) / 2} L${50 + s * 15} ${y} M50 55 L${50 + s * feet} 95`}
          />
        );
      })}
    </svg>
  );
}
function Card({
  item: i,
  choose,
  save,
}: {
  item: Item;
  choose: (i: Item) => void;
  save: (i: Item) => void;
}) {
  const u = useUrl(i.blob);
  const video = i.blob.type.startsWith("video");
  return (
    <article>
      {video ? (
        <video controls src={u} />
      ) : (
        <button disabled={i.trash} onClick={() => choose(i)}>
          <img alt={i.name} src={u} style={{ filter: films[i.edit.film] }} />
        </button>
      )}
      <div className="row">
        <span>{i.name}</span>
        <a href={u} download={i.name} aria-label="Download original">
          <Download size={17} />
        </a>
        <button
          aria-label="Favorite"
          className={i.favorite ? "on" : ""}
          onClick={() => save({ ...i, favorite: !i.favorite })}
        >
          <Star size={18} />
        </button>
        <button
          aria-label={i.trash ? "Restore" : "Trash"}
          onClick={() => save({ ...i, trash: !i.trash })}
        >
          {i.trash ? <RotateCcw size={18} /> : <Trash2 size={18} />}
        </button>
      </div>
    </article>
  );
}
export function Library({
  roll,
  pick,
  choose,
  save,
}: {
  roll: Item[];
  pick: () => void;
  choose: (i: Item) => void;
  save: (i: Item) => void;
}) {
  const [tab, set] = useState("All"),
    [search, query] = useState("");
  const results = roll.filter(
    (i) =>
      !i.trash === (tab !== "Trash") &&
      (tab !== "Favorites" || i.favorite) &&
      i.name.toLowerCase().includes(search.toLowerCase()),
  );
  return (
    <div className="library">
      <div className="row">
        <h1>Library</h1>
        <button className="primary" onClick={pick}>
          <Upload size={18} />
          Import
        </button>
      </div>
      <div className="tabs">
        {["All", "Favorites", "Trash"].map((t) => (
          <button
            key={t}
            className={t === tab ? "on" : ""}
            onClick={() => set(t)}
          >
            {t}
          </button>
        ))}
        <input
          type="search"
          placeholder="Search photos"
          value={search}
          onChange={(e) => query(e.target.value)}
        />
      </div>
      {!results.length ? (
        <div className="empty">
          <h2>
            {roll.length ? "No matching media" : "Your local library is empty"}
          </h2>
          <p>Imported photos and captures stay in this browser.</p>
          <button onClick={pick} className="primary">
            Import photograph
          </button>
        </div>
      ) : (
        <div className="cards">
          {results.map((i) => (
            <Card key={i.id} item={i} choose={choose} save={save} />
          ))}
        </div>
      )}
    </div>
  );
}
export function Lab({
  item,
  pick,
  save,
  toast,
}: {
  item?: Item;
  pick: () => void;
  save: (i: Item) => void;
  toast: (s: string) => void;
}) {
  const url = useUrl(item?.blob),
    img = useRef<HTMLImageElement>(null),
    preview = useRef<HTMLDivElement>(null),
    [stack, history] = useState<Edit[]>([item?.edit || initial]),
    [index, at] = useState(0),
    [before, compare] = useState(false),
    [format, type] = useState("jpeg"),
    [quality, q] = useState(95),
    [tab, section] = useState("Film");
  const edit = stack[index];
  function set(next: Edit) {
    compare(false);
    history([...stack.slice(0, index + 1), next]);
    at(index + 1);
  }
  function canvas(full = false) {
    const m = img.current!;
    return draw(
      m,
      m.naturalWidth / m.naturalHeight,
      1,
      before && !full ? initial : edit,
      full ? Infinity : 1440,
    );
  }
  function render() {
    if (img.current?.naturalWidth) preview.current?.replaceChildren(canvas());
  }
  useEffect(() => {
    render();
  }, [edit, before, url]);
  async function output(share: boolean) {
    try {
      const blob = await encode(canvas(true), "image/" + format, quality / 100),
        file = new File([blob], "Optix." + format, { type: blob.type });
      if (share && navigator.canShare?.({ files: [file] })) {
        await navigator.share({ files: [file] });
        return;
      }
      if (share) toast("Sharing unavailable · downloading instead");
      const a = document.createElement("a");
      a.download = file.name;
      a.href = URL.createObjectURL(blob);
      a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 30000);
    } catch {
      toast("Export canceled or unavailable");
    }
  }
  if (!item)
    return (
      <div className="empty">
        <h1>Film Lab</h1>
        <p>Import an original to start developing it.</p>
        <button className="primary" onClick={pick}>
          <Upload size={18} />
          Import photograph
        </button>
      </div>
    );
  return (
    <div className="lab">
      <div className="develop">
        <img hidden ref={img} src={url || undefined} alt="" onLoad={render} />
        <div ref={preview} className="canvas" />
        <div className="history">
          <button
            disabled={!index}
            aria-label="Undo"
            onClick={() => at(index - 1)}
          >
            <Undo2 />
          </button>
          <button
            disabled={index === stack.length - 1}
            aria-label="Redo"
            onClick={() => at(index + 1)}
          >
            <Redo2 />
          </button>
          <button onClick={() => compare(!before)}>
            <Eye />
            {before ? "After" : "Before"}
          </button>
          <button onClick={() => set(initial)}>
            <RotateCcw />
            Reset
          </button>
        </div>
      </div>
      <aside>
        <div className="row">
          <h2>Film Lab</h2>
          <button
            className="primary"
            onClick={() =>
              save({ ...item, id: item.id || String(Date.now()), edit })
            }
          >
            <Save size={16} />
            Save
          </button>
        </div>
        <div className="tabs">
          {["Film", "Light & color", "Frame", "Export"].map((t) => (
            <button
              key={t}
              className={tab === t ? "on" : ""}
              onClick={() => section(t)}
            >
              {t}
            </button>
          ))}
        </div>
        {tab === "Film" ? (
          <div className="filmstrip">
            {Object.keys(films).map((f) => (
              <button
                key={f}
                className={edit.film === f ? "on" : ""}
                onClick={() => set({ ...edit, film: f })}
              >
                <img
                  alt=""
                  src={url || undefined}
                  style={{ filter: films[f] }}
                />
                {f}
              </button>
            ))}
          </div>
        ) : tab === "Light & color" ? (
          <Adjust edit={edit} set={set} />
        ) : tab === "Frame" ? (
          <>
            <label>
              Thickness {edit.Border}%
              <input
                type="range"
                min={0}
                max={25}
                value={edit.Border}
                onChange={(e) => set({ ...edit, Border: +e.target.value })}
              />
            </label>
            <div className="choices">
              {["#ffffff", "#111111"].map((color, i) => (
                <button
                  key={color}
                  className={edit.color === color ? "on" : ""}
                  onClick={() => set({ ...edit, color })}
                >
                  {i ? "Black" : "White"}
                </button>
              ))}
            </div>
            <label>
              Caption
              <input
                type="text"
                value={edit.caption}
                maxLength={100}
                onChange={(e) => set({ ...edit, caption: e.target.value })}
              />
            </label>
          </>
        ) : (
          <>
            <div className="choices">
              {["jpeg", "png"].map((f) => (
                <button
                  key={f}
                  className={format === f ? "on" : ""}
                  onClick={() => type(f)}
                >
                  {f.toUpperCase()}
                </button>
              ))}
            </div>
            {format === "jpeg" && (
              <label>
                Quality {quality}%
                <input
                  type="range"
                  min={1}
                  max={100}
                  value={quality}
                  onChange={(e) => q(+e.target.value)}
                />
              </label>
            )}
            <div className="row">
              <button className="primary" onClick={() => output(false)}>
                <Download size={18} />
                Export
              </button>
              <button onClick={() => output(true)}>
                <Share2 size={18} />
                Share
              </button>
            </div>
          </>
        )}
      </aside>
    </div>
  );
}
