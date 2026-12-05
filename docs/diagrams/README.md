# Sơ đồ của PRD

Mã nguồn sơ đồ nằm trong thư mục này. Ảnh xuất ra nằm trong `img/`.

| Tệp | Loại | Mục PRD |
| --- | --- | --- |
| `use-case.puml` | Use case (PlantUML) | 6.1 |
| `activity-purchase.puml` | Activity (PlantUML) | 6.2 |
| `activity-lock-modes.puml` | Activity (PlantUML) | 6.3 |
| `sequence-idempotency.mmd` | Sequence (Mermaid) | 6.4 |
| `sequence-out-of-stock.mmd` | Sequence (Mermaid) | 6.5 |
| `activity-reconcile.puml`, `sequence-timeout-reconcile.mmd` | Activity, sequence | 6.6 |
| `sequence-cancel-release.mmd` | Sequence (Mermaid) | 6.7 |
| `sequence-redis.mmd` | Sequence (Mermaid) | 6.8 |
| `state-order.mmd` | State (Mermaid) | 6.9 |
| `state-reservation.mmd` | State (Mermaid) | 6.10 |
| `sequence-simulation.mmd` | Sequence (Mermaid) | 6.11 |
| `erd-order-db.mmd`, `erd-inventory-db.mmd` | ERD (Mermaid) | 14.3 |

## Xuất ảnh

Chạy trong thư mục `diagrams/`:

```bash
docker run --rm -u "$(id -u):$(id -g)" -v "$PWD":/data -w /data \
  plantuml/plantuml -tpng -charset UTF-8 -o img *.puml

for f in *.mmd; do
  npx -y @mermaid-js/mermaid-cli -i "$f" -o "img/${f%.mmd}.png" -s 2 -b white
done
```

Đã render bằng PlantUML 1.2026.10 (image `plantuml/plantuml`) và `@mermaid-js/mermaid-cli` qua `npx`.
