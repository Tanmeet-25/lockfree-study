"""
Regenerates all tables and figures with 99.9% confidence intervals (error bars)
from the JMH JSON output. It is the same as analyze.py; this name is kept for
convenience.

Usage:  python analysis/plot_with_ci.py results
"""
from analyze import main

if __name__ == "__main__":
    main()
