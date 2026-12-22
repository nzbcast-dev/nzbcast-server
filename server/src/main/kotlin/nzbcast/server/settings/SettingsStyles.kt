package nzbcast.server.settings

/** Shared Canopy palette and layout styles for sign-in, first-run password setup, and sectioned settings. */
internal const val SETTINGS_STYLE = """
    :root {
      --ground: #1f2e25;
      --raised: #2b3b31;
      --field: #18241d;
      --line: #3d5044;
      --accent: #e0b45e;
      --text: #f2ebdd;
      --muted: #a9b5a0;
      --ok: #b9e4a8;
      --ok-background: #1c3525;
      --error: #ffb4ab;
      --error-background: #3b2022;
      --error-line: #b45d5d;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      font: 16px/1.45 system-ui, -apple-system, sans-serif;
      background: var(--ground);
      color: var(--text);
    }
    header, .saved, .error-banner, form {
      max-width: 48rem;
      margin: 0 auto;
      padding: 0 1.25rem;
    }
    header {
      padding-top: 2.25rem;
      padding-bottom: 1.25rem;
    }
    .header-top {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      justify-content: space-between;
      gap: .75rem 1.5rem;
    }
    .header-links {
      display: flex;
      align-items: center;
      gap: 1rem;
      font-size: .9rem;
    }
    .health-check {
      display: inline-flex;
      align-items: center;
      gap: .4rem;
      padding: 0;
      border: 0;
      border-radius: 4px;
      background: transparent;
      color: var(--accent);
      font-weight: 400;
      text-decoration: underline;
      text-underline-offset: 2px;
    }
    .health-check:hover:not(:disabled) { color: var(--text); }
    .health-icon {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      width: 1rem;
      height: 1rem;
      vertical-align: middle;
    }
    .health-icon:not(.is-loading):empty { display: none; }
    .health-icon.is-loading::before {
      content: "";
      width: .85rem;
      height: .85rem;
      border: 2px solid var(--line);
      border-top-color: var(--accent);
      border-radius: 50%;
      animation: nzb-spin .7s linear infinite;
    }
    .health-icon.is-ok { color: var(--ok); }
    .health-icon.is-fail { color: var(--error); }
    @keyframes nzb-spin {
      to { transform: rotate(360deg); }
    }
    h1 { margin: 0 0 .45rem; font-size: 2rem; letter-spacing: -.01em; }
    h2 { margin: 0; font-size: 1.15rem; }
    h3 { margin: 0; font-size: 1rem; }
    a { color: var(--accent); text-underline-offset: 2px; }
    .muted { margin: .25rem 0 0; color: var(--muted); }
    .saved, .error-banner {
      margin-bottom: 1rem;
      padding: .8rem 1rem;
      border-radius: 10px;
      font-weight: 600;
    }
    .saved { background: var(--accent); color: var(--ground); }
    .error-banner {
      background: var(--error-background);
      color: var(--error);
      border: 1px solid var(--error-line);
    }
    .tabs {
      display: flex;
      flex-wrap: wrap;
      gap: .45rem;
      margin-bottom: 1.15rem;
      padding: .35rem;
      border-radius: 12px;
      background: var(--field);
      border: 1px solid var(--line);
    }
    .tab {
      flex: 1 1 auto;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      gap: .45rem;
      padding: .55rem .85rem;
      border: 0;
      border-radius: 8px;
      background: transparent;
      color: var(--muted);
      font: inherit;
      font-size: .92rem;
      font-weight: 600;
      cursor: pointer;
    }
    .tab:hover { color: var(--text); }
    .tab.active {
      background: var(--raised);
      color: var(--accent);
      box-shadow: inset 0 0 0 1px var(--line);
    }
    .tab-badge {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      min-width: 1.25rem;
      height: 1.25rem;
      padding: 0 .35rem;
      border-radius: 999px;
      background: var(--error);
      color: #241012;
      font-size: .75rem;
      font-weight: 700;
    }
    .tab-badge[hidden], .tab-panel[hidden], [hidden] { display: none !important; }
    .sections { display: grid; gap: 1.25rem; padding-bottom: 6rem; }
    .tab-panel { display: grid; gap: 1.25rem; }
    section {
      padding: 1.25rem 1.4rem 1.4rem;
      border-radius: 14px;
      background: var(--raised);
    }
    .section-head {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-start;
      justify-content: space-between;
      gap: .75rem 1rem;
    }
    .fields {
      display: grid;
      grid-template-columns: repeat(6, 1fr);
      gap: 1rem .9rem;
      margin-top: 1.1rem;
    }
    label, .field-group {
      grid-column: span 6;
      display: flex;
      flex-direction: column;
      gap: .3rem;
      min-width: 0;
    }
    @media (min-width: 34rem) {
      .span2 { grid-column: span 2; }
      .span3 { grid-column: span 3; }
      .span4 { grid-column: span 4; }
    }
    .label {
      display: flex;
      align-items: center;
      gap: .35rem;
      font-size: .875rem;
      font-weight: 600;
    }
    .required { color: var(--accent); font-weight: 700; }
    input[type=text], input[type=password], input[type=url], input[type=number], select {
      width: 100%;
      padding: .6rem .7rem;
      font: inherit;
      color: inherit;
      background: var(--field);
      border: 1px solid var(--line);
      border-radius: 8px;
    }
    input::placeholder { color: #6f7d6c; }
    input:focus, select:focus {
      outline: 2px solid var(--accent);
      outline-offset: 1px;
      border-color: transparent;
    }
    .field-invalid input, .field-invalid select {
      border-color: var(--error-line);
      background: var(--error-background);
    }
    .field-error {
      color: var(--error);
      font-size: .82rem;
      font-weight: 500;
      min-height: 0;
    }
    .hint { color: var(--muted); font-size: .8rem; }
    .status { grid-column: span 6; margin: .5rem 0 0; font-size: .875rem; }
    .working { color: var(--ok); }
    .failed { color: var(--error); }
    .inline-actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: .6rem .85rem;
      margin-top: .25rem;
    }
    .clear-toggle, .checkbox-row {
      display: inline-flex;
      flex-direction: row;
      align-items: center;
      gap: .45rem;
      font-size: .85rem;
      color: var(--muted);
      cursor: pointer;
    }
    .clear-toggle input[type=checkbox], .checkbox-row input[type=checkbox] {
      width: auto;
      margin: 0;
      accent-color: var(--accent);
      cursor: pointer;
    }
    .checkbox-group {
      border: 0;
      margin: 0;
      padding: 0;
    }
    .checkbox-group legend {
      padding: 0;
      margin-bottom: .5rem;
    }
    .checkbox-choices {
      display: flex;
      flex-wrap: wrap;
      gap: .6rem 1.2rem;
    }
    .checkbox-field {
      justify-content: flex-end;
      padding-bottom: .35rem;
    }
    .card-list {
      display: grid;
      gap: .9rem;
      margin-top: 1rem;
    }
    .item-card {
      padding: 1rem 1.05rem;
      border: 1px solid var(--line);
      border-radius: 12px;
      background: var(--field);
    }
    .card-header {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: .65rem;
      padding-bottom: .75rem;
      border-bottom: 1px solid var(--line);
    }
    .card-title-wrap {
      display: flex;
      align-items: center;
      gap: .6rem;
      min-width: 0;
    }
    .priority-badge {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      min-width: 2rem;
      height: 1.7rem;
      padding: 0 .5rem;
      border-radius: 999px;
      background: var(--raised);
      color: var(--accent);
      font-size: .82rem;
      font-weight: 700;
    }
    .card-title { font-weight: 600; overflow-wrap: anywhere; }
    .card-actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: .4rem;
    }
    .card-footer {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: .75rem;
      margin-top: .9rem;
      padding-top: .75rem;
      border-top: 1px solid var(--line);
    }
    .test-row {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: .65rem;
    }
    .test-result {
      font-size: .85rem;
      font-weight: 500;
      padding: .2rem .55rem;
      border-radius: 6px;
    }
    .test-result.ok { background: var(--ok-background); color: var(--ok); }
    .test-result.fail { background: var(--error-background); color: var(--error); }
    .test-result.loading { color: var(--muted); }
    button {
      font: inherit;
      font-weight: 600;
      border-radius: 999px;
      cursor: pointer;
    }
    button:disabled { opacity: .45; cursor: not-allowed; }
    .button-secondary, .button-danger, .button-accent, .remove, .add {
      padding: .38rem .85rem;
      font-size: .85rem;
      background: transparent;
      border: 1px solid var(--line);
      color: var(--text);
    }
    .button-secondary:hover:not(:disabled) { border-color: var(--accent); color: var(--accent); }
    .button-danger, .remove { color: var(--error); border-color: var(--error-line); }
    .button-danger:hover:not(:disabled), .remove:hover:not(:disabled) { background: var(--error-background); }
    .button-accent, .add { color: var(--accent); border-color: var(--accent); }
    .button-accent:hover:not(:disabled), .add:hover:not(:disabled) {
      background: rgba(224, 180, 94, 0.14);
    }
    .add-row { margin-top: 1rem; display: flex; justify-content: flex-start; }
    .info-box {
      display: grid;
      gap: .5rem;
      margin-top: 1.1rem;
      padding: .9rem 1rem;
      border: 1px solid var(--line);
      border-radius: 10px;
      background: var(--field);
      font-size: .9rem;
    }
    .info-links { display: flex; flex-wrap: wrap; align-items: center; gap: 1rem; }
    button:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
    footer {
      position: sticky;
      bottom: 0;
      margin: 0 -1.25rem;
      padding: 1rem 1.25rem;
      background: linear-gradient(transparent, var(--ground) 40%);
      text-align: right;
    }
    input[type=submit] {
      width: auto;
      padding: .7rem 1.6rem;
      font: inherit;
      font-weight: 600;
      color: var(--ground);
      background: var(--accent);
      border: 0;
      border-radius: 999px;
      cursor: pointer;
    }
    input[type=submit]:focus-visible { outline: 2px solid var(--text); outline-offset: 2px; }
""".trimIndent()
