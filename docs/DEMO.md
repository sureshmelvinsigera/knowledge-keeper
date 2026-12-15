# Demo script (2–3 minutes)

The video and GIFs have not been recorded yet — this is the shot list. Record locally with the app
running (`docker compose up -d`, `./mvnw spring-boot:run`, open http://localhost:8080).

1. **The problem (15s).** One sentence: "Every organization wants AI over private documents; almost none can send them to a cloud API."
2. **Before/after (30s).** Show `demo/` transcripts: same question, generic answer vs. answer from the vault.
3. **Cited Q&A (40s).** Ask *"What did we decide about JWT rotation?"* Show the two citation chips; click one — the document opens in the side panel.
4. **Time travel (40s).** Set From/To to 2025 and ask about the payment service → only the 2025 design doc. Tick "include history" after editing a file → the superseded version appears in amber.
5. **Library (15s).** Point at the curator's summaries and tags in the left panel.
6. **Zero egress (30s).** Network tab or `lsof -i` while asking a question: only localhost. Close with the eval scores.

GIF candidates: citation click-through; date-scoped question; history toggle.
