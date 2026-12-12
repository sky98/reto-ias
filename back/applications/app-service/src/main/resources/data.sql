-- Datos de ejemplo del enunciado (4.1). Los valores al corte ya incluyen
-- todos los pagos aplicados hasta el final del 30-nov-2026 en Colombia.

INSERT INTO tarjeta (id, cliente_id, numero_ultimos4, numero_hash, franquicia, estado,
                     cupo_total, interes_mora, cuota_manejo, interes_corriente,
                     capital_facturado, capital_no_facturado, fecha_corte, fecha_limite_pago)
VALUES
    ('TC-118204', 'P-3017', '8821', 'd1edd19e23088613e25c5db850dff9ba9282a68e43bdfe8eba7da11851c2aceb',
     'VISA', 'ACTIVA', 8000000, 12480, 54900, 182340, 610000, 3420000, DATE '2026-11-30', DATE '2026-12-15'),
    ('TC-118377', 'P-3017', '3391', '5a675f1339d6861712e54117eb71e2f966d3902893f5ac4893db51a11e11f557',
     'MASTERCARD', 'BLOQUEADA', 3000000, 0, 32500, 41870, 205000, 640000, DATE '2026-11-30', DATE '2026-12-15'),
    ('TC-118590', 'P-3017', '0640', '0e9adca2ba06eefd5f9d4d1cdb3b53c1ffdda0edcb9fb2dbe79f1abce8b2fd0f',
     'VISA', 'CANCELADA', 1500000, 0, 0, 6300, 0, 0, DATE '2026-11-30', DATE '2026-12-15'),
    ('TC-220871', 'P-4450', '1203', 'ba19520c7f255110b4a99fe903e982a875589f3e9d7b24786f9481066ffb9d8c',
     'VISA', 'ACTIVA', 5000000, 0, 29900, 88000, 300000, 1200000, DATE '2026-11-30', DATE '2026-12-15'),
    ('TC-301557', 'P-5562', '5577', '0bb28016cd2e00d293e729b6bcb7327c71d628ed2b065a269a255e742293eddd',
     'MASTERCARD', 'COBRO_JURIDICO', 2000000, 145600, 0, 0, 0, 1870000, DATE '2026-11-30', DATE '2026-12-15')
ON CONFLICT (id) DO NOTHING;

-- Pagos registrados desde el corte (4.1). El pago del 2026-12-01T03:20Z es del
-- 30-nov 22:20 en Colombia: ya está incluido en los valores al corte.
INSERT INTO pago (id, tarjeta_id, cuenta_origen_ultimos4, cuenta_origen_hash, monto,
                  estado, canal, recibido_en, creado_en)
VALUES
    ('PG-2026-0081150', 'TC-118204', '9908', '74fb25bcae00f292a748d262ab7058fc817d609c86b014e634d44e0eefccef7a',
     300000, 'APLICADO', 'WEB', TIMESTAMPTZ '2026-12-01 03:20:00+00', TIMESTAMPTZ '2026-12-01 03:20:00+00'),
    ('PG-2026-0081377', 'TC-118204', '9917', '53a5d67455504551d798461770bcc6f1f7de0813fe40da928f7727084422ae84',
     400000, 'REVERSADO', 'WEB', TIMESTAMPTZ '2026-12-05 14:05:00+00', TIMESTAMPTZ '2026-12-05 14:05:00+00'),
    ('PG-2026-0081902', 'TC-118204', '9908', '74fb25bcae00f292a748d262ab7058fc817d609c86b014e634d44e0eefccef7a',
     250000, 'APLICADO', 'OFICINA', TIMESTAMPTZ '2026-12-10 16:30:00+00', TIMESTAMPTZ '2026-12-10 16:30:00+00'),
    ('PG-2026-0082010', 'TC-118377', '9908', '74fb25bcae00f292a748d262ab7058fc817d609c86b014e634d44e0eefccef7a',
     279370, 'APLICADO', 'WEB', TIMESTAMPTZ '2026-12-11 13:15:00+00', TIMESTAMPTZ '2026-12-11 13:15:00+00'),
    ('PG-2026-0082655', 'TC-118204', '9908', '74fb25bcae00f292a748d262ab7058fc817d609c86b014e634d44e0eefccef7a',
     120000, 'APLICADO', 'WEB', TIMESTAMPTZ '2026-12-16 02:40:00+00', TIMESTAMPTZ '2026-12-16 02:40:00+00')
ON CONFLICT (id) DO NOTHING;

-- 300 pagos históricos APLICADO de TC-118204, entre 2018 y el 29-nov-2026.
-- Son anteriores al corte: no afectan el pendiente, existen para volumen y para
-- castigar consultas que no filtran por fecha.
INSERT INTO pago (id, tarjeta_id, cuenta_origen_ultimos4, cuenta_origen_hash, monto,
                  estado, canal, recibido_en, creado_en, motivo)
SELECT
    'PG-HIST-' || LPAD(g::text, 4, '0'),
    'TC-118204',
    '9908',
    '74fb25bcae00f292a748d262ab7058fc817d609c86b014e634d44e0eefccef7a',
    10000 + ((g % 40) * 5000),
    'APLICADO',
    'WEB',
    TIMESTAMPTZ '2018-01-01 09:00:00-05' + ((g - 1) * INTERVAL '10 days 21 hours'),
    TIMESTAMPTZ '2018-01-01 09:00:00-05' + ((g - 1) * INTERVAL '10 days 21 hours'),
    'HISTORICO'
FROM generate_series(1, 300) AS g
ON CONFLICT (id) DO NOTHING;
