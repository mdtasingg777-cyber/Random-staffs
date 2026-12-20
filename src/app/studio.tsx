"use client";
import { useState, useEffect, useRef, type ReactNode } from "react";
import {
  Aperture,
  Camera,
  ScanLine,
  PersonStanding,
  Film,
  Images,
  Settings,
  ChevronDown,
  ChevronUp,
  SwitchCamera,
  Grid3X3,
  Timer,
  ZapOff,
  Zap,
  Sun,
  X,
  Upload,
  Image as ImageIcon,
  SlidersHorizontal,
  Download,
  Pause,
  Play,
} from "lucide-react";
import {
  initial,
  store,
  filter,
  films,
  encode,
  draw,
  measure,
  type Edit,
  type Item,
} from "./media";
import { Library, Lab, Adjust, Pose, useUrl } from "./tools";
const nav = ["Camera", "Auto Frame", "Pose Coach", "Film Lab", "Library"];
const icons = [Camera, ScanLine, PersonStanding, Film, Images];
export default function Studio({ apk }: { apk: boolean }) {
  const [page, setPage] = useState(0),
    [panel, setPanel] = useState(""),
    [toast, msg] = useState(""),
    [mode, setMode] = useState("Photo"),
    [grid, setGrid] = useState(true),
    [timer, time] = useState(0),
    [ratio, aspect] = useState("Full"),
    [zoom, scale] = useState(1),
    [hist, showHist] = useState(true),
    [edit, set] = useState(initial),
    [roll, items] = useState<Item[]>([]),
    [active, select] = useState<Item>(),
    [stream, live] = useState<MediaStream>(),
    [front, flip] = useState(false),
    [flash, light] = useState(false),
    [count, down] = useState(0),
    [rec, record] = useState<MediaRecorder>(),
    [paused, pause] = useState(false),
    [focus, point] = useState([50, 50]),
    [stats, report] = useState<ReturnType<typeof measure>>(),
    [pose, guide] = useState(0),
    [alpha, opacity] = useState(0.78),
    [permission, denied] = useState(false);
  const file = useRef<HTMLInputElement>(null),
    video = useRef<HTMLVideoElement>(null),
    sample = useRef<HTMLImageElement>(null),
    frame = useRef<HTMLDivElement>(null),
    session = useRef(0);
  const photo = roll.find((i) => !i.trash && !i.blob.type.startsWith("video")),
    thumb = useUrl(photo?.blob);
  const track = stream?.getVideoTracks()[0];
  const props = track?.getCapabilities?.() as
    | (MediaTrackCapabilities & { torch?: boolean; pointsOfInterest?: unknown })
    | undefined;
  const open = (name: string) => setPanel(panel === name ? "" : name);
  function go(i: number) {
    if (rec) {
      msg("Stop recording before switching");
      return;
    }
    setPage(i);
    setPanel("");
    down(0);
    if (i !== 0) setMode("Photo");
    if (i > 2) {
      stop();
    }
  }
  function stop() {
    session.current++;
    stream?.getTracks().forEach((t) => t.stop());
    live(undefined);
    light(false);
  }
  useEffect(() => {
    store()
      .then(items)
      .catch(() => msg("Local storage unavailable"));
  }, []);
  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => msg(""), 3400);
    return () => clearTimeout(t);
  }, [toast]);
  useEffect(() => {
    if (stream && video.current) video.current.srcObject = stream;
    const hide = () => {
      if (document.hidden) {
        rec?.stop();
        stop();
        down(0);
      }
    };
    document.addEventListener("visibilitychange", hide);
    return () => document.removeEventListener("visibilitychange", hide);
  }, [stream, rec]);
  useEffect(
    () => () => {
      stream?.getTracks().forEach((t) => t.stop());
    },
    [stream],
  );
  useEffect(() => {
    function key(e: KeyboardEvent) {
      if (e.key === "Escape") setPanel("");
    }
    window.addEventListener("keydown", key);
    return () => window.removeEventListener("keydown", key);
  }, []);
  useEffect(() => {
    if (page >= 3) return;
    function update() {
      const f = frame.current,
        m = stream ? video.current : sample.current;
      if (!f || !m) return;
      try {
        const reading = measure(
          draw(m, f.clientWidth / f.clientHeight, zoom, edit, 180),
        );
        report((old) => {
          const a = old?.guide,
            b = reading.guide;
          if (a && b) {
            b.x = b.x * 0.3 + a.x * 0.7;
            b.y = b.y * 0.3 + a.y * 0.7;
            b.size = b.size * 0.3 + a.size * 0.7;
          }
          return reading;
        });
      } catch {
        report(undefined);
      }
    }
    update();
    const t = setInterval(update, 400);
    return () => clearInterval(t);
  }, [page, stream, zoom, edit, ratio]);
  async function enable(selfie = false) {
    setPanel("");
    stop();
    const n = session.current;
    try {
      const s = await navigator.mediaDevices.getUserMedia({
        video: {
          width: { ideal: 3840 },
          facingMode: selfie ? { exact: "user" } : { ideal: "environment" },
        },
      });
      if (n !== session.current) {
        s.getTracks().forEach((t) => t.stop());
        return;
      }
      live(s);
      flip(selfie);
      denied(false);
      s.getVideoTracks()[0].onended = () => {
        live(undefined);
        msg("Camera disconnected");
      };
    } catch {
      denied(true);
      setPanel("Source");
    }
  }
  async function save(item: Item) {
    try {
      items(await store(item));
      if (item.id === active?.id) select(item.trash ? undefined : item);
      return true;
    } catch {
      msg("Save failed. Check local storage.");
      return false;
    }
  }
  async function add(blob: Blob, name: string, recipe = initial) {
    const item = { id: Date.now().toString(), name, blob, edit: recipe };
    if (await save(item)) {
      if (blob.type.startsWith("video")) {
        msg("Video saved to Library");
        return;
      }
      select(item);
      go(3);
    }
  }
  async function importFile(blob: File) {
    try {
      const img = await createImageBitmap(blob);
      img.close();
      await add(blob, blob.name);
    } catch {
      msg("Unable to import this image");
    }
  }
  async function sampleLab() {
    if (!sample.current) {
      go(3);
      return;
    }
    const f = frame.current!;
    const crop =
      ratio === "Full" && zoom === 1
        ? sample.current.naturalWidth / sample.current.naturalHeight
        : f.clientWidth / f.clientHeight;
    try {
      const blob = await encode(draw(sample.current, crop, zoom));
      select({ id: "", name: "Fuji · Sample", blob, edit });
      go(3);
    } catch {
      msg("Sample not ready");
    }
  }
  async function shoot() {
    if (rec) {
      rec.stop();
      return;
    }
    if (!stream || !video.current) {
      open("Source");
      return;
    }
    if (mode === "Video") {
      try {
        const recorder = new MediaRecorder(stream),
          chunks: Blob[] = [];
        recorder.ondataavailable = (e) => {
          if (e.data.size) chunks.push(e.data);
        };
        recorder.onstop = () => {
          record(undefined);
          pause(false);
          if (chunks.length)
            add(new Blob(chunks, { type: recorder.mimeType }), "Video");
        };
        recorder.start();
        record(recorder);
        msg("Recording original stream · no audio");
      } catch {
        msg("Video recording unavailable");
      }
      return;
    }
    if (timer && !count) {
      down(timer);
      return;
    }
    down(0);
    const f = frame.current!;
    try {
      await add(
        await encode(draw(video.current, f.clientWidth / f.clientHeight, zoom)),
        "Photo",
        edit,
      );
    } catch {
      msg("Camera not ready");
    }
  }
  useEffect(() => {
    if (!count) return;
    const t = setTimeout(() => {
      if (count === 1) shoot();
      else down(count - 1);
    }, 1000);
    return () => clearTimeout(t);
  }, [count]);
  const drawer = (title: string, content: ReactNode) => (
    <section className={"drawer " + (panel === "Film looks" ? "wide" : "")}>
      <div className="row">
        <h2>{title}</h2>
        <button aria-label="Close panel" onClick={() => setPanel("")}>
          <X size={19} />
        </button>
      </div>
      {content}
    </section>
  );
  const options = <T extends string | number>(
    opts: T[],
    value: T,
    change: (v: T) => void,
  ) => (
    <div className="choices">
      {opts.map((o) => (
        <button
          key={o}
          className={value === o ? "on" : ""}
          onClick={() => {
            change(o);
            setPanel("");
          }}
        >
          {typeof o === "number" ? (o ? o + "s" : "Off") : o}
        </button>
      ))}
    </div>
  );
  const g = stats?.guide,
    ev = edit.Exposure;
  return (
    <main>
      <header>
        <div className="brand">
          <Aperture />
          NEXORA <span>OPTIX</span>
        </div>
        <nav>
          {nav.map((label, i) => {
            const Icon = icons[i];
            return (
              <button
                key={label}
                className={page === i ? "on" : ""}
                onClick={() => go(i)}
              >
                <Icon />
                {label}
              </button>
            );
          })}
        </nav>
        <button
          className="gear"
          aria-label="Settings"
          onClick={() => open("Settings")}
        >
          <Settings />
        </button>
      </header>
      <input
        hidden
        type="file"
        accept="image/*"
        ref={file}
        onChange={(e) => {
          const f = e.target.files?.[0];
          if (f) importFile(f);
          e.target.value = "";
        }}
      />
      {page < 3 ? (
        <>
          <div className="stage">
            <div
              className="frame"
              ref={frame}
              style={
                ratio === "Full"
                  ? {}
                  : {
                      aspectRatio: ratio.replace(":", "/"),
                      height: "auto",
                      width: "auto",
                      maxWidth: "100%",
                      maxHeight: "100%",
                      minHeight:
                        "min(100cqh, " +
                        (100 * Number(ratio.split(":")[1])) /
                          Number(ratio.split(":")[0]) +
                        "cqw)",
                    }
              }
              onClick={(e) => {
                if (panel) {
                  setPanel("");
                  return;
                }
                const r = e.currentTarget.getBoundingClientRect(),
                  x = (e.clientX - r.x) / r.width,
                  y = (e.clientY - r.y) / r.height;
                point([x * 100, y * 100]);
                if (props?.pointsOfInterest)
                  track
                    ?.applyConstraints({
                      advanced: [
                        {
                          pointsOfInterest: [{ x, y }],
                        } as MediaTrackConstraintSet,
                      ],
                    })
                    .catch(() => msg("Tap focus unavailable"));
                else
                  msg(
                    stream
                      ? "Focus point control unavailable"
                      : "Reference point · sample scene",
                  );
              }}
            >
              {stream ? (
                <video
                  ref={video}
                  autoPlay
                  muted
                  playsInline
                  style={{ transform: `scale(${zoom})`, filter: filter(edit) }}
                />
              ) : (
                <img
                  ref={sample}
                  src="/fuji.jpg"
                  alt="Mount Fuji and Chureito pagoda at sunset · sample scene"
                  style={{ transform: `scale(${zoom})`, filter: filter(edit) }}
                />
              )}
              {grid && <div className="thirds" />}
              {page === 0 && mode !== "Vision" && (
                <div
                  className="target"
                  style={{ left: focus[0] + "%", top: focus[1] + "%" }}
                >
                  <i />
                  <i />
                  <i />
                  <i />
                  <b />
                  <Sun size={20} />
                </div>
              )}
              {page === 1 && g && (
                <div
                  className="recommend"
                  style={{
                    left: g.x * 100 + "%",
                    top: g.y * 100 + "%",
                    width: g.size * 100 + "%",
                    height: g.size * 100 + "%",
                  }}
                />
              )}
              {page === 2 && <Pose id={pose} opacity={alpha} />}
            </div>
            <div className="quick glass">
              <button
                aria-label="Flash"
                onClick={() => {
                  if (!props?.torch) {
                    msg("Torch unavailable for this source");
                    return;
                  }
                  track
                    ?.applyConstraints({
                      advanced: [{ torch: !flash } as MediaTrackConstraintSet],
                    })
                    .then(() => light(!flash))
                    .catch(() => msg("Torch unavailable"));
                }}
              >
                {flash ? <Zap /> : <ZapOff />}
              </button>
              <button
                aria-label="Timer"
                onClick={() => open("Timer")}
                className={timer ? "on" : ""}
              >
                {timer ? timer + "s" : <Timer />}
              </button>
              <button
                aria-label="Aspect ratio"
                onClick={() => open("Aspect ratio")}
              >
                <span className="ratio">{ratio.toUpperCase()}</span>
              </button>
              <button
                aria-label="Grid"
                className={grid ? "on" : ""}
                onClick={() => setGrid(!grid)}
              >
                <Grid3X3 />
              </button>
            </div>
            <button
              className="source glass"
              disabled={!!rec}
              onClick={() => open("Source")}
            >
              <i />
              {stream ? "Live camera" : "Sample scene"}
              <ChevronDown size={15} />
            </button>
            {hist && (
              <div className="hist glass" aria-label="Luminance histogram">
                {stats?.histogram.map((h, i) => (
                  <i key={i} style={{ height: h + "%" }} />
                ))}
              </div>
            )}
            <div className="zoom glass">
              {[1, 1.5, 2, 3].map((z) => (
                <button
                  key={z}
                  className={zoom === z ? "on" : ""}
                  onClick={() => scale(z)}
                >
                  {z}
                  {z === zoom ? "×" : ""}
                </button>
              ))}
            </div>
            <button className="ev glass" onClick={() => open("Exposure")}>
              <Sun size={17} />
              {ev > 0 ? "+" : ""}
              {ev.toFixed(1)} EV
            </button>
            {(page === 1 || mode === "Vision") && (
              <div className="guidance glass">
                {mode === "Vision"
                  ? "Luminance analysis · Object models unavailable"
                  : g
                    ? `${g.tip} · ${g.score}/100 placement & spread`
                    : "No distinct detail cluster"}
              </div>
            )}
            {!!count && (
              <button className="count" onClick={() => down(0)}>
                {count}
              </button>
            )}
          </div>
          <footer>
            {page === 2 ? (
              <button
                className="posepick on"
                onClick={() => open("Pose guide")}
              >
                Pose {pose + 1} / 216 <ChevronUp size={15} />
              </button>
            ) : (
              <div className="modes">
                {(page === 1
                  ? ["Auto Frame"]
                  : ["Video", "Photo", "Vision"]
                ).map((m) => (
                  <button
                    key={m}
                    disabled={!!rec}
                    className={mode === m || page === 1 ? "on" : ""}
                    onClick={() => {
                      setMode(m);
                      setPanel("");
                    }}
                  >
                    {m}
                  </button>
                ))}
              </div>
            )}
            <div className="dock">
              <button className="looks" onClick={() => open("Film looks")}>
                <span className="stack">
                  <img
                    src="/fuji.jpg"
                    alt=""
                    style={{ filter: films[edit.film] }}
                  />
                </span>
                <span>
                  <small>Film look</small>
                  {edit.film}
                </span>
                <ChevronUp size={16} />
              </button>
              <div className="capture">
                <button
                  className="thumb"
                  aria-label="Open library"
                  onClick={() => go(4)}
                >
                  <img src={thumb || "/fuji.jpg"} alt="" />
                </button>
                <button
                  className={
                    "shutter " +
                    (mode === "Video" ? "red " : "") +
                    (rec ? "recording" : "")
                  }
                  aria-label={
                    rec
                      ? "Stop recording"
                      : stream
                        ? "Capture"
                        : "Choose camera source"
                  }
                  onClick={() => (count ? down(0) : shoot())}
                >
                  <i />
                </button>
                {rec ? (
                  <button
                    className="round"
                    aria-label="Pause or resume"
                    onClick={() => {
                      if (paused) rec.resume();
                      else rec.pause();
                      pause(!paused);
                    }}
                  >
                    {paused ? <Play /> : <Pause />}
                  </button>
                ) : (
                  <button
                    className="round"
                    aria-label="Switch camera"
                    onClick={() => enable(stream ? !front : false)}
                  >
                    <SwitchCamera />
                  </button>
                )}
              </div>
              <button className="advanced" onClick={() => open("Controls")}>
                <SlidersHorizontal />
                <span>Controls</span>
                <ChevronUp size={16} />
              </button>
            </div>
          </footer>
        </>
      ) : page === 4 ? (
        <Library
          roll={roll}
          save={save}
          pick={() => file.current?.click()}
          choose={(i) => {
            select(i);
            go(3);
          }}
        />
      ) : (
        <Lab
          key={active?.id ?? photo?.id}
          item={active ?? photo}
          pick={() => file.current?.click()}
          save={async (i) => {
            if (await save(i)) {
              select(i);
              msg("Edit saved");
              go(4);
            }
          }}
          toast={msg}
        />
      )}
      {panel && <div className="shade" onClick={() => setPanel("")} />}
      {panel === "Source" &&
        drawer(
          "Camera source",
          <>
            {permission && (
              <p>
                Camera unavailable. Check device access and browser permissions,
                or import a photograph.
              </p>
            )}
            <button className="primary" onClick={() => enable()}>
              <Camera size={18} />
              Enable camera
            </button>
            <button onClick={() => file.current?.click()}>
              <Upload size={18} />
              Import photograph
            </button>
            {stream ? (
              <button
                onClick={() => {
                  stop();
                  setPanel("");
                }}
              >
                <ImageIcon />
                Use sample scene
              </button>
            ) : (
              <button onClick={sampleLab}>
                <Film size={18} />
                Edit sample in Film Lab
              </button>
            )}
          </>,
        )}
      {panel === "Settings" &&
        drawer(
          panel,
          <>
            <button onClick={() => showHist(!hist)}>
              Luminance histogram {hist ? "On" : "Off"}
            </button>
            <button onClick={() => setGrid(!grid)}>
              Grid {grid ? "On" : "Off"}
            </button>
            <button
              onClick={() => {
                set(initial);
                scale(1);
                time(0);
                aspect("Full");
                setGrid(true);
                showHist(true);
                setPanel("");
              }}
            >
              Reset camera controls
            </button>
            {apk && (
              <>
                <a href="/nexora-debug.apk" download>
                  <Download size={18} />
                  Android debug APK
                </a>
                <a href="/nexora-android.zip" download>
                  <Download size={18} />
                  Android source & reports
                </a>
              </>
            )}
            <p>
              Photos stay in this browser. Export before clearing site data.
              Browser edition · manual sensor and RAW controls unavailable.
            </p>
          </>,
        )}
      {panel === "Film looks" &&
        drawer(
          panel,
          <div className="filmstrip">
            {Object.keys(films).map((f) => (
              <button
                key={f}
                className={edit.film === f ? "on" : ""}
                onClick={() => {
                  set({ ...edit, film: f });
                  setPanel("");
                }}
              >
                <img alt="" src="/fuji.jpg" style={{ filter: films[f] }} />
                {f}
              </button>
            ))}
          </div>,
        )}
      {panel === "Timer" && drawer(panel, options([0, 3, 5, 10], timer, time))}
      {panel === "Aspect ratio" &&
        drawer(
          panel,
          options(["Full", "16:9", "4:3", "1:1", "3:4"], ratio, aspect),
        )}
      {["Exposure", "Controls"].includes(panel) &&
        drawer(
          panel,
          <>
            <Adjust edit={edit} set={set} only={panel === "Exposure"} />
            <button onClick={() => set(initial)}>Reset</button>
          </>,
        )}
      {panel === "Pose guide" &&
        drawer(
          panel,
          <>
            <p>
              Full length · Eye level, about 3 m away. Reference only; live
              landmarks require Android.
            </p>
            <label>
              Guide {pose + 1}
              <input
                type="range"
                min={0}
                max={215}
                value={pose}
                onChange={(e) => guide(+e.target.value)}
              />
            </label>
            <label>
              Opacity
              <input
                type="range"
                value={alpha * 100}
                onChange={(e) => opacity(+e.target.value / 100)}
              />
            </label>
          </>,
        )}
      {toast && (
        <div className="toast" role="status">
          {toast}
        </div>
      )}
    </main>
  );
}
