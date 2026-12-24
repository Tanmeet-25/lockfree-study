"""
Turns the raw results of the study into tables (CSV) and figures (PNG) for the paper.

Usage:
    python analysis/analyze.py results

Reads:   results/jmh/threads-*.json, results/delayed_thread.csv, results/consumecpu_calibration.json,
         lincheck-tests/target/surefire-reports/*.xml (if Lincheck was run)
Writes:  results/tables/*.csv, results/figures/*.png, results/summary.md
Needs:   pip install pandas matplotlib scipy
"""
import json
import sys
from pathlib import Path

import numpy as np
import pandas as pd
import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
import matplotlib.ticker  # noqa: E402,F401
from scipy.optimize import curve_fit  # noqa: E402
from scipy import stats  # noqa: E402

CI_LEVEL = 0.999          # confidence level for JMH results (same as JMH's own error)
USL_BOOTSTRAP = 500       # bootstrap resamples for the USL parameter intervals
USL_CI_LEVEL = 0.95       # bootstrap interval for USL parameters


def ci_halfwidth(values, level=CI_LEVEL):
    """Half-width of a Student-t confidence interval for the mean of the values."""
    v = np.asarray([x for x in values if np.isfinite(x)], float)
    if len(v) < 2:
        return np.nan
    return stats.t.ppf(0.5 + level / 2, len(v) - 1) * v.std(ddof=1) / np.sqrt(len(v))


def hist_percentile(pairs, q):
    """Percentile q (0-100) of a JMH histogram given as [[value, count], ...]."""
    if not pairs:
        return np.nan
    arr = np.array(pairs, float)
    order = np.argsort(arr[:, 0])
    vals, cnt = arr[order, 0], arr[order, 1]
    cum = np.cumsum(cnt)
    idx = np.searchsorted(cum, q / 100.0 * cum[-1])
    return vals[min(idx, len(vals) - 1)]


def pm(x, e, digits=2):
    """'value ± error' text for tables."""
    if not np.isfinite(e):
        return f"{x:.{digits}f}"
    return f"{x:.{digits}f} ± {e:.{digits}f}"

# One fixed colour and marker per implementation role, the same in every figure.
# Markers make the lines distinguishable in black-and-white print too.
ROLE = {
    "synchronized": ("#257de0", "o", "synchronized (lock)"),
    "reentrantlock": ("#f47230", "s", "ReentrantLock (lock)"),
    "treiber": ("#00b894", "^", "Treiber (lock-free)"),
    "michael-scott": ("#00b894", "^", "Michael-Scott (lock-free)"),
    "treiber-backoff": ("#f2a600", "D", "Treiber + backoff"),
    "michael-scott-backoff": ("#f2a600", "D", "Michael-Scott + backoff"),
    "treiber-stamped": ("#ee7fac", "v", "Treiber, ABA-safe (stamped)"),
    "michael-scott-stamped": ("#ee7fac", "v", "Michael-Scott, ABA-safe (stamped)"),
    "jdk-clq": ("#008a17", "P", "ConcurrentLinkedQueue (JDK)"),
}
ORDER = {"stack": ["synchronized", "reentrantlock", "treiber", "treiber-backoff", "treiber-stamped"],
         "queue": ["synchronized", "reentrantlock", "michael-scott", "michael-scott-backoff",
                   "michael-scott-stamped", "jdk-clq"]}
PLAIN = {"stack": "treiber", "queue": "michael-scott"}
CONTENTION = ["high", "medium", "low"]
INK, INK2, GRID = "#1f1f1f", "#6b6b6b", "#e6e6e6"

plt.rcParams.update({
    "font.size": 9, "axes.titlesize": 10, "axes.labelsize": 9, "legend.fontsize": 8,
    "axes.edgecolor": INK2, "axes.labelcolor": INK, "xtick.color": INK2, "ytick.color": INK2,
    "axes.spines.top": False, "axes.spines.right": False, "axes.grid": True,
    "grid.color": GRID, "grid.linewidth": 0.6, "lines.linewidth": 2, "lines.markersize": 6,
    "savefig.dpi": 300, "savefig.bbox": "tight", "font.family": "DejaVu Sans",
})


def label(impl):
    return ROLE[impl][2]


# ---------------------------------------------------------------- loading
def load_jmh(results):
    rows = []
    files = sorted((results / "jmh").glob("threads-*.json"))
    if not files:
        return pd.DataFrame()
    for f in files:
        for r in json.loads(f.read_text()):
            structure = "stack" if "StackBenchmark" in r["benchmark"] else "queue"
            pm_ = r["primaryMetric"]
            pct = pm_.get("scorePercentiles", {})
            # Per-iteration values (all forks pooled) for confidence intervals and the USL bootstrap.
            iters = [x for fork in pm_.get("rawData", []) for x in fork]
            p99_iters = []
            for fork in pm_.get("rawDataHistogram", []):
                for it in fork:
                    p99_iters.append(hist_percentile(it, 99.0))
            rows.append({
                "structure": structure,
                "implementation": r["params"]["impl"],
                "contention": r["params"]["contention"],
                "threads": int(r["threads"]),
                "mode": r["mode"],
                "score": float(pm_["score"]),
                "error": float(pm_["scoreError"]) if str(pm_.get("scoreError", "NaN")) != "NaN" else np.nan,
                "unit": pm_["scoreUnit"],
                "forks": int(r.get("forks", 1)),
                "iterations": iters,
                "p99_ci": ci_halfwidth(p99_iters) if p99_iters else np.nan,
                "p50": float(pct.get("50.0", np.nan)),
                "p99": float(pct.get("99.0", np.nan)),
                "p999": float(pct.get("99.9", np.nan)),
            })
    return pd.DataFrame(rows)


def usl(n, lam, sigma, kappa):
    return lam * n / (1 + sigma * (n - 1) + kappa * n * (n - 1))


# ---------------------------------------------------------------- tables
def throughput_tables(df, tables):
    t = df[df["mode"] == "thrpt"].copy()
    # JMH reports operations per microsecond = millions of operations per second.
    # ci999_error = half-width of JMH's 99.9% confidence interval.
    t = t.rename(columns={"score": "throughput_Mpairs_per_s", "error": "ci999_error"})
    key = ["structure", "implementation", "contention"]
    base = t[t["threads"] == 1].set_index(key)
    x1 = [base["throughput_Mpairs_per_s"].get(tuple(r), np.nan) for r in t[key].to_numpy()]
    e1 = [base["ci999_error"].get(tuple(r), np.nan) for r in t[key].to_numpy()]
    t["speedup"] = t["throughput_Mpairs_per_s"] / np.array(x1)
    # Error propagation for a ratio of two independent measurements.
    t["speedup_ci999"] = t["speedup"] * np.sqrt((t["ci999_error"] / t["throughput_Mpairs_per_s"]) ** 2
                                                + (np.array(e1) / np.array(x1)) ** 2)
    t["efficiency"] = t["speedup"] / t["threads"]
    t = t.sort_values(["structure", "contention", "implementation", "threads"])
    cols = ["structure", "implementation", "contention", "threads", "forks", "throughput_Mpairs_per_s",
            "ci999_error", "speedup", "speedup_ci999", "efficiency"]
    t[cols].round(4).to_csv(tables / "throughput.csv", index=False)

    s = df[df["mode"] == "sample"].copy()
    s = s.rename(columns={"score": "mean_us", "p50": "p50_us", "p99": "p99_us", "p999": "p99_9_us",
                          "p99_ci": "p99_ci999_us"})
    s = s.sort_values(["structure", "contention", "implementation", "threads"])
    s[["structure", "implementation", "contention", "threads", "mean_us", "p50_us", "p99_us", "p99_ci999_us",
       "p99_9_us"]].round(4).to_csv(tables / "latency.csv", index=False)

    # Paper-ready tables with "value ± 99.9% CI".
    for struct in ORDER:
        for name, data, col, err, digits in [("throughput", t, "throughput_Mpairs_per_s", "ci999_error", 2),
                                             ("p99_latency", s, "p99_us", "p99_ci999_us", 1)]:
            d = data[data["structure"] == struct].copy()
            if d.empty:
                continue
            d["cell"] = [pm(a, b, digits) for a, b in zip(d[col], d[err])]
            w = d.pivot_table(index=["contention", "threads"], columns="implementation", values="cell", aggfunc="first")
            w = w[[c for c in ORDER[struct] if c in w.columns]]
            w.to_csv(tables / f"{name}_with_ci_{struct}.csv")

    # Wide, paper-ready view: one row per structure/contention/threads, one column per implementation.
    for struct in ORDER:
        w = t[t["structure"] == struct].pivot_table(index=["contention", "threads"], columns="implementation",
                                                    values="throughput_Mpairs_per_s")
        if not w.empty:
            w = w[[c for c in ORDER[struct] if c in w.columns]]
            w["best"] = w.idxmax(axis=1)
            w.round(3).to_csv(tables / f"throughput_wide_{struct}.csv")
    return t, s


def ratio_table(t, struct, variant, name, tables):
    plain = PLAIN[struct]
    a = t[(t["structure"] == struct) & (t["implementation"] == variant)]
    b = t[(t["structure"] == struct) & (t["implementation"] == plain)]
    m = a.merge(b, on=["contention", "threads"], suffixes=("_variant", "_plain"))
    if m.empty:
        return pd.DataFrame()
    out = pd.DataFrame({
        "structure": struct, "variant": variant, "baseline": plain,
        "contention": m["contention"], "threads": m["threads"],
        "variant_Mpairs_per_s": m["throughput_Mpairs_per_s_variant"],
        "baseline_Mpairs_per_s": m["throughput_Mpairs_per_s_plain"],
    })
    out["change_percent"] = 100 * (out["variant_Mpairs_per_s"] / out["baseline_Mpairs_per_s"] - 1)
    return out.round(3)


def fit_usl(n, x):
    p, _ = curve_fit(usl, n, x, p0=[x[0] if n[0] == 1 else x.max(), 0.05, 0.001],
                     bounds=([0, 0, 0], [np.inf, 1, np.inf]), maxfev=50000)
    return p


def usl_peak(p):
    grid = np.arange(1, 129)
    return int(grid[np.argmax(usl(grid, *p))])


def usl_table(t, tables):
    rng = np.random.default_rng(12345)
    lo_q, hi_q = 100 * (1 - USL_CI_LEVEL) / 2, 100 * (1 + USL_CI_LEVEL) / 2
    rows = []
    for (struct, impl, cont), g in t.groupby(["structure", "implementation", "contention"]):
        g = g.sort_values("threads")
        n, x = g["threads"].to_numpy(float), g["throughput_Mpairs_per_s"].to_numpy(float)
        if len(n) < 3:
            continue
        try:
            p = fit_usl(n, x)
        except Exception:
            continue
        # Bootstrap: resample the measurement iterations at each thread count and refit.
        boot = []
        raw = [np.asarray(v, float) for v in g["iterations"]]
        if all(len(v) >= 2 for v in raw):
            for _ in range(USL_BOOTSTRAP):
                xb = np.array([rng.choice(v, size=len(v), replace=True).mean() for v in raw])
                try:
                    pb = fit_usl(n, xb)
                    boot.append([pb[0], pb[1], pb[2], usl_peak(pb)])
                except Exception:
                    pass
        boot = np.array(boot) if boot else np.full((1, 4), np.nan)
        lo, hi = np.nanpercentile(boot, lo_q, axis=0), np.nanpercentile(boot, hi_q, axis=0)
        pred = usl(n, *p)
        ss_res, ss_tot = np.sum((x - pred) ** 2), np.sum((x - x.mean()) ** 2)
        r2 = 1 - ss_res / ss_tot if ss_tot > 0 else np.nan
        peak = usl_peak(p)  # thread count with the highest predicted throughput
        rows.append({"structure": struct, "implementation": impl, "contention": cont,
                     "lambda_Mpairs_per_s": p[0], "lambda_ci_low": lo[0], "lambda_ci_high": hi[0],
                     "sigma_contention": p[1], "sigma_ci_low": lo[1], "sigma_ci_high": hi[1],
                     "kappa_coherence": p[2], "kappa_ci_low": lo[2], "kappa_ci_high": hi[2],
                     "peak_threads_N_star": peak, "peak_ci_low": lo[3], "peak_ci_high": hi[3],
                     "r_squared": r2, "bootstrap_resamples": len(boot) if np.isfinite(boot).all() else 0,
                     "fit_quality": "good" if r2 >= 0.9 else ("fair" if r2 >= 0.8 else "poor")})
    u = pd.DataFrame(rows)
    if not u.empty:
        u.round(5).to_csv(tables / "usl_fit.csv", index=False)
        f = lambda v, a, b, d: f"{v:.{d}f} [{a:.{d}f}, {b:.{d}f}]" if np.isfinite(a) else f"{v:.{d}f}"
        paper = pd.DataFrame({
            "structure": u.structure, "implementation": u.implementation, "contention": u.contention,
            "lambda": [f(*r, 3) for r in u[["lambda_Mpairs_per_s", "lambda_ci_low", "lambda_ci_high"]].to_numpy()],
            "sigma": [f(*r, 3) for r in u[["sigma_contention", "sigma_ci_low", "sigma_ci_high"]].to_numpy()],
            "kappa": [f(*r, 4) for r in u[["kappa_coherence", "kappa_ci_low", "kappa_ci_high"]].to_numpy()],
            "peak_threads": [f(*r, 0) for r in u[["peak_threads_N_star", "peak_ci_low", "peak_ci_high"]].to_numpy()],
            "r_squared": u.r_squared.round(3)})
        paper.to_csv(tables / f"usl_fit_with_ci{int(USL_CI_LEVEL * 100)}.csv", index=False)
    return u


def lincheck_table(results, tables):
    """Collects pass/fail of every Lincheck test from the Maven test reports."""
    import xml.etree.ElementTree as ET
    reports = results.resolve().parent / "lincheck-tests" / "target" / "surefire-reports"
    rows = []
    for f in sorted(reports.glob("TEST-*.xml")):
        for case in ET.parse(f).getroot().iter("testcase"):
            failed = case.find("failure") is not None or case.find("error") is not None
            cls = case.get("classname", "").split(".")[-1]
            control = "Control" in cls
            if control:
                result = "FAILED (control not caught!)" if failed else "PASSED (bug in broken stack was found)"
            else:
                result = "FAILED" if failed else "PASSED"
            rows.append({"test_class": cls, "mode": case.get("name", "").replace("()", ""),
                         "time_s": float(case.get("time", "0") or 0), "result": result})
    t = pd.DataFrame(rows)
    if not t.empty:
        t.to_csv(tables / "lincheck.csv", index=False)
    return t


# ---------------------------------------------------------------- figures
def thread_axis(ax, threads):
    ax.set_xscale("log", base=2)
    ax.set_xticks(threads)
    ax.set_xticklabels([str(x) for x in threads])
    ax.minorticks_off()
    ax.set_xlabel("Threads")


def legend_below(fig, axes):
    handles, labels = axes[0].get_legend_handles_labels()
    fig.legend(handles, labels, loc="upper center", ncol=3, frameon=False, bbox_to_anchor=(0.5, -0.02))


def per_contention_figure(data, struct, ycol, ylabel, title, path, logy=False, ideal=False, ecol=None):
    d = data[data["structure"] == struct]
    if d.empty:
        return
    threads = sorted(d["threads"].unique())
    fig, axes = plt.subplots(1, 3, figsize=(10, 3.2), constrained_layout=True)
    for ax, cont in zip(axes, CONTENTION):
        for impl in ORDER[struct]:
            g = d[(d["implementation"] == impl) & (d["contention"] == cont)].sort_values("threads")
            if g.empty:
                continue
            c, mk, _ = ROLE[impl]
            if ecol and ecol in g and g[ecol].notna().any():
                y, e = g[ycol].to_numpy(float), np.nan_to_num(g[ecol].to_numpy(float))
                lower = np.minimum(e, y * 0.95) if logy else e  # keep log-scale bars above zero
                ax.errorbar(g["threads"], y, yerr=[lower, e], color=c, marker=mk, label=label(impl),
                            capsize=2.5, elinewidth=1, capthick=1)
            else:
                ax.plot(g["threads"], g[ycol], color=c, marker=mk, label=label(impl))
        if ideal:
            ax.plot(threads, threads, color=INK2, linestyle="--", linewidth=1, label="ideal (linear)")
        thread_axis(ax, threads)
        if logy:
            ax.set_yscale("log")
            ax.yaxis.set_major_locator(matplotlib.ticker.LogLocator(base=10, subs=(1.0, 2.0, 5.0)))
            ax.yaxis.set_major_formatter(matplotlib.ticker.FormatStrFormatter("%g"))
            ax.yaxis.set_minor_formatter(matplotlib.ticker.NullFormatter())
        ax.set_title(f"{cont.capitalize()} contention", color=INK)
    for ax in axes:
        ax.set_ylim(bottom=0) if not logy else None
    axes[0].set_ylabel(ylabel)
    fig.suptitle(title + (" (error bars: 99.9% CI; " if ecol else " (") + "each panel has its own scale)", color=INK)
    legend_below(fig, axes)
    fig.savefig(path)
    plt.close(fig)


def usl_figure(t, u, struct, path):
    d = t[(t["structure"] == struct) & (t["contention"] == "low")]
    if d.empty or u.empty:
        return
    threads = sorted(d["threads"].unique())
    fig, ax = plt.subplots(figsize=(5.5, 3.6))
    grid = np.linspace(min(threads), max(threads), 200)
    for impl in ORDER[struct]:
        g = d[d["implementation"] == impl].sort_values("threads")
        f = u[(u["structure"] == struct) & (u["implementation"] == impl) & (u["contention"] == "low")]
        if g.empty:
            continue
        c, mk, _ = ROLE[impl]
        ax.errorbar(g["threads"], g["throughput_Mpairs_per_s"], yerr=np.nan_to_num(g["ci999_error"].to_numpy(float)),
                    linestyle="none", color=c, marker=mk, label=label(impl), capsize=2.5, elinewidth=1)
        if not f.empty:
            r = f.iloc[0]
            ax.plot(grid, usl(grid, r.lambda_Mpairs_per_s, r.sigma_contention, r.kappa_coherence),
                    color=c, linewidth=1.2, alpha=0.8)
    thread_axis(ax, threads)
    ax.set_ylabel("Throughput (million pairs/s)")
    ax.set_title(f"{struct.capitalize()}: measured points (99.9% CI) and USL fit (low contention)",
                 color=INK, fontsize=9)
    ax.legend(frameon=False, loc="best")
    fig.savefig(path)
    plt.close(fig)


def delayed_summary(d):
    """Median and spread over repetitions; throughput kept relative to both baselines."""
    if "repeat" not in d:
        d = d.assign(repeat=1)
    keys = ["structure", "implementation", "lock_free"]
    piv = d.pivot_table(index=keys + ["repeat"], columns="scenario",
                        values=["worker_pairs_per_sec", "max_latency_ms"], aggfunc="first")
    rows = []
    for k, g in piv.groupby(level=[0, 1, 2]):
        thr, lat = g["worker_pairs_per_sec"], g["max_latency_ms"]
        row = dict(zip(keys, k))
        row["repeats"] = len(g)
        q = lambda v, p: float(np.nanpercentile(v, p)) if len(v) else np.nan
        for sc in [c for c in ["workers-only", "baseline", "delayed"] if c in thr]:
            tag = sc.replace("-", "_")
            row[f"{tag}_pairs_per_sec_median"] = q(thr[sc], 50)
            row[f"{tag}_max_latency_ms_median"] = q(lat[sc], 50)
            row[f"{tag}_max_latency_ms_q1"] = q(lat[sc], 25)
            row[f"{tag}_max_latency_ms_q3"] = q(lat[sc], 75)
        for ref in [c for c in ["baseline", "workers-only"] if c in thr]:
            ratio = 100 * thr["delayed"] / thr[ref]          # per repetition, then summarised
            tag = "vs_" + ref.replace("-", "_")
            row[f"retained_{tag}_median"] = q(ratio, 50)
            row[f"retained_{tag}_q1"] = q(ratio, 25)
            row[f"retained_{tag}_q3"] = q(ratio, 75)
            row[f"retained_{tag}_min"] = q(ratio, 0)
            row[f"retained_{tag}_max"] = q(ratio, 100)
        rows.append(row)
    out = pd.DataFrame(rows)
    order = {(s_, i): n for n, (s_, i) in enumerate((s_, i) for s_ in ORDER for i in ORDER[s_])}
    out["_o"] = [order.get((a_, b_), 99) for a_, b_ in zip(out.structure, out.implementation)]
    return out.sort_values("_o").drop(columns="_o")


def delayed_figure(dt, path):
    if dt.empty:
        return
    ref = "workers_only" if "retained_vs_workers_only_median" in dt else "baseline"
    panels = [(f"retained_vs_{ref}", "Throughput kept (%) vs " + ref.replace("_", "-") + " run"),
              ("delayed_max_latency_ms", "Worst worker latency (ms)")]
    fig, axes = plt.subplots(1, 2, figsize=(10, 3.8))
    for ax, (metric, ylabel) in zip(axes, panels):
        med = metric + "_median"
        lo, hi = (metric + "_q1", metric + "_q3")
        xs, vals, errs, colors, names = [], [], [], [], []
        pos = 0
        for struct in ["stack", "queue"]:
            for impl in ORDER[struct]:
                r = dt[(dt["structure"] == struct) & (dt["implementation"] == impl)]
                if r.empty:
                    continue
                r = r.iloc[0]
                xs.append(pos); vals.append(r[med]); colors.append(ROLE[impl][0]); names.append(f"{struct}: {impl}")
                errs.append((r[med] - r[lo], r[hi] - r[med]) if lo in r and np.isfinite(r[lo]) else (0, 0))
                pos += 1
            pos += 0.6
        e = np.array(errs).T
        ax.bar(xs, vals, color=colors, width=0.8, edgecolor="white", linewidth=1,
               yerr=e if e.any() else None, capsize=3, error_kw={"elinewidth": 1, "ecolor": INK})
        ax.set_xticks(xs)
        ax.set_xticklabels(names, rotation=60, ha="right", fontsize=7)
        ax.set_ylabel(ylabel)
        ax.grid(axis="x", visible=False)
        tops = [v + (e[1][i] if e.size else 0) for i, v in enumerate(vals)]
        for p, v, top in zip(xs, vals, tops):
            ax.annotate(f"{v:.0f}", (p, top), ha="center", va="bottom", fontsize=7, color=INK, xytext=(0, 2),
                        textcoords="offset points")
    axes[0].axhline(100, color=INK2, linestyle="--", linewidth=1)
    n = int(dt["repeats"].max())
    fig.suptitle(f"Delayed-thread experiment: one thread paused mid-operation (median of {n} runs; "
                 "whiskers: interquartile range)", color=INK, y=1.0)
    fig.savefig(path)
    plt.close(fig)


def calibration_table(results, tables):
    f = results / "consumecpu_calibration.json"
    if not f.exists():
        return pd.DataFrame()
    rows = [{"tokens": int(r["params"]["tokens"]), "ns_per_call": r["primaryMetric"]["score"],
             "ci999_ns": r["primaryMetric"]["scoreError"]} for r in json.loads(f.read_text())]
    c = pd.DataFrame(rows).sort_values("tokens")
    c.round(2).to_csv(tables / "consumecpu_calibration.csv", index=False)
    return c


# ---------------------------------------------------------------- main
def main():
    results = Path(sys.argv[1] if len(sys.argv) > 1 else "results")
    if not results.exists():
        sys.exit(f"Folder not found: {results}")
    tables = results / "tables"
    figures = results / "figures"
    tables.mkdir(exist_ok=True)
    figures.mkdir(exist_ok=True)
    summary = ["# Summary of results", ""]
    env = results / "environment.txt"
    if env.exists():
        summary += ["## Test machine", "", "```", env.read_text().strip(), "```", ""]

    lincheck = lincheck_table(results, tables)
    if not lincheck.empty:
        summary += ["## Correctness (Lincheck)", ""]
        for r in lincheck.itertuples():
            summary.append(f"- {r.test_class} / {r.mode}: {r.result}")
        summary += ["", "jcstress results: open jcstress-tests/results/index.html (see README).", ""]

    df = load_jmh(results)
    if df.empty:
        print("No JMH results found in", results / "jmh")
    else:
        t, s = throughput_tables(df, tables)
        ratios = []
        for struct in ORDER:
            for suffix, name in [("-backoff", "backoff"), ("-stamped", "aba")]:
                r = ratio_table(t, struct, PLAIN[struct] + suffix, name, tables)
                if not r.empty:
                    ratios.append(r)
        if ratios:
            allr = pd.concat(ratios)
            allr[allr["variant"].str.endswith("backoff")].to_csv(tables / "backoff_effect.csv", index=False)
            allr[allr["variant"].str.endswith("stamped")].to_csv(tables / "aba_safety_cost.csv", index=False)
        u = usl_table(t, tables)

        for struct in ORDER:
            per_contention_figure(t, struct, "throughput_Mpairs_per_s", "Throughput (million pairs/s)",
                                  f"{struct.capitalize()}: throughput vs threads", figures / f"{struct}_throughput.png",
                                  ecol="ci999_error")
            per_contention_figure(t, struct, "speedup", "Speedup S(n) = X(n) / X(1)",
                                  f"{struct.capitalize()}: speedup vs threads", figures / f"{struct}_speedup.png",
                                  ideal=True, ecol="speedup_ci999")
            per_contention_figure(s.rename(columns={"p99_ci999_us": "p99_ci"}), struct, "p99_us",
                                  "99th-percentile latency (µs, log scale)",
                                  f"{struct.capitalize()}: tail latency vs threads", figures / f"{struct}_p99_latency.png",
                                  logy=True, ecol="p99_ci")
            usl_figure(t, u, struct, figures / f"{struct}_usl_fit.png")

        summary += ["## Performance (JMH)", ""]
        maxt = t["threads"].max()
        for struct in ORDER:
            for cont in CONTENTION:
                g = t[(t["structure"] == struct) & (t["contention"] == cont)]
                if g.empty:
                    continue
                for n in sorted({1, maxt}):
                    h = g[g["threads"] == n].sort_values("throughput_Mpairs_per_s", ascending=False)
                    if h.empty:
                        continue
                    best, worst = h.iloc[0], h.iloc[-1]
                    summary.append(f"- {struct}, {cont} contention, {n} thread(s): fastest = {best.implementation} "
                                   f"({best.throughput_Mpairs_per_s:.2f} M pairs/s), slowest = {worst.implementation} "
                                   f"({worst.throughput_Mpairs_per_s:.2f} M pairs/s)")
        if ratios:
            summary += ["", "Average change vs. the plain lock-free version (all thread counts):", ""]
            for r in pd.concat(ratios).groupby(["structure", "variant", "contention"])["change_percent"].mean().items():
                summary.append(f"- {r[0][0]} {r[0][1]}, {r[0][2]} contention: {r[1]:+.1f}%")
        if not u.empty:
            for cont in CONTENTION:
                summary += ["", f"Universal Scalability Law ({cont} contention):", ""]
                for r in u[u["contention"] == cont].itertuples():
                    summary.append(f"- {r.structure} {r.implementation}: sigma = {r.sigma_contention:.3f}, "
                                   f"kappa = {r.kappa_coherence:.4f}, best thread count = {r.peak_threads_N_star}, "
                                   f"R^2 = {r.r_squared:.3f} ({r.fit_quality} fit)")
        summary.append("")

    cal = calibration_table(results, tables)
    if not cal.empty:
        summary += ["## consumeCPU calibration", ""]
        for r in cal.itertuples():
            summary.append(f"- {r.tokens} tokens: {r.ns_per_call:.1f} ± {r.ci999_ns:.1f} ns per call (99.9% CI)")
        summary.append("")

    dfile = results / "delayed_thread.csv"
    if dfile.exists():
        d = pd.read_csv(dfile)
        dt = delayed_summary(d)
        dt.round(3).to_csv(tables / "delayed_thread_summary.csv", index=False)
        delayed_figure(dt, figures / "delayed_thread.png")
        summary += ["## Delayed-thread experiment", "",
                    f"One thread paused for {int(d['stall_ms'].iloc[0])} ms in the middle of an operation every "
                    f"{int(d['period_ms'].iloc[0])} ms; {int(dt['repeats'].max())} repetition(s); medians "
                    "with interquartile range [Q1, Q3].", ""]
        for r in dt.to_dict("records"):
            kind = "lock-free" if r["lock_free"] else "lock-based"
            line = f"- {r['structure']} {r['implementation']} ({kind}): "
            for ref in ["workers_only", "baseline"]:
                k = f"retained_vs_{ref}"
                if f"{k}_median" in r:
                    line += (f"kept {r[k + '_median']:.0f}% [{r[k + '_q1']:.0f}, {r[k + '_q3']:.0f}] of the "
                             f"{ref.replace('_', '-')} throughput; ")
            line += (f"worst latency {r['delayed_max_latency_ms_median']:.1f} ms "
                     f"[{r['delayed_max_latency_ms_q1']:.1f}, {r['delayed_max_latency_ms_q3']:.1f}]")
            summary.append(line)
        summary.append("")

    aba = results / "aba_demo.txt"
    if aba.exists():
        summary += ["## ABA demonstration", "", "```", aba.read_text().strip(), "```", ""]

    (results / "summary.md").write_text("\n".join(summary), encoding="utf-8")
    print("Tables :", tables)
    print("Figures:", figures)
    print("Summary:", results / "summary.md")


if __name__ == "__main__":
    main()
