INSERT INTO project_template (id, author_id, name, who_can_use, description, comment, structure, status)
VALUES
    (
        '19000000-0000-0000-0000-000000000001'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban Standard Delivery',
        NULL,
        'Universal project template for day-to-day feature delivery and execution.',
        'Balanced starting point for product and engineering teams with a standard delivery workflow.',
        $json$
        {
          "title": "Standard Delivery Project",
          "comment": "Delivery workflow for product or feature execution.",
          "board_style": {
            "layout": "kanban",
            "density": "comfortable",
            "theme": "default"
          },
          "task_reminder_frequency": "weekly",
          "architecture_layers": ["backend", "frontend", "integration"],
          "architecture_source_types": ["api", "queue"]
        }
        $json$::jsonb,
        $json$
        {
          "lifecycle": "active",
          "domain_profile": "delivery",
          "template_origin": "flexikanban_standard"
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000002'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban Product Discovery',
        NULL,
        'Project template for discovery, validation and product research loops.',
        'Useful for hypothesis validation, interviews, backlog shaping and product discovery cadences.',
        $json$
        {
          "title": "Product Discovery Project",
          "comment": "Discovery workflow for research, validation and product shaping.",
          "board_style": {
            "layout": "kanban",
            "density": "comfortable",
            "theme": "discovery"
          },
          "task_reminder_frequency": "weekly",
          "architecture_layers": ["frontend", "analytics"],
          "architecture_source_types": ["research", "feedback"]
        }
        $json$::jsonb,
        $json$
        {
          "lifecycle": "active",
          "domain_profile": "discovery",
          "template_origin": "flexikanban_standard"
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000003'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban DWH Delivery',
        NULL,
        'Project template for DWH, ETL/ELT and analytical data-platform delivery.',
        'Optimized for warehouse workstreams, data contracts, transformation and observability.',
        $json$
        {
          "title": "DWH Delivery Project",
          "comment": "DWH workflow for pipelines, marts, data quality and release support.",
          "board_style": {
            "layout": "kanban",
            "density": "comfortable",
            "theme": "data"
          },
          "task_reminder_frequency": "daily",
          "architecture_layers": ["dwh", "analytics", "integration", "storage"],
          "architecture_source_types": ["etl", "elt"]
        }
        $json$::jsonb,
        $json$
        {
          "lifecycle": "active",
          "domain_profile": "dwh",
          "workflow": "dwh_pipeline",
          "template_origin": "flexikanban_standard"
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000004'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban Incident & Support',
        NULL,
        'Project template for support queues, incident response and operations work.',
        'Good starting point for operational teams that need triage, escalation and follow-up flows.',
        $json$
        {
          "title": "Incident & Support Project",
          "comment": "Operational workflow for support queues, incidents and service follow-up.",
          "board_style": {
            "layout": "kanban",
            "density": "compact",
            "theme": "support"
          },
          "task_reminder_frequency": "daily",
          "architecture_layers": ["backend", "security", "integration"],
          "architecture_source_types": ["webhook", "alert"]
        }
        $json$::jsonb,
        $json$
        {
          "lifecycle": "active",
          "domain_profile": "support",
          "workflow": "incident_response",
          "template_origin": "flexikanban_standard"
        }
        $json$::jsonb
    )
ON CONFLICT (id) DO UPDATE
SET author_id = EXCLUDED.author_id,
    name = EXCLUDED.name,
    who_can_use = EXCLUDED.who_can_use,
    description = EXCLUDED.description,
    comment = EXCLUDED.comment,
    structure = EXCLUDED.structure,
    status = EXCLUDED.status;

INSERT INTO kanban_template (id, author_id, name, who_can_use, description, comment, structure, status)
VALUES
    (
        '19000000-0000-0000-0000-000000000011'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban Delivery Board',
        NULL,
        'Default delivery board for feature execution.',
        'Reusable board template for standard implementation and release preparation.',
        $json$
        {
          "title": "Delivery Board",
          "comment": "Core delivery workflow for implementation and release preparation.",
          "board_style": {
            "layout": "kanban",
            "density": "comfortable",
            "delivery_view": true
          },
          "personal_style": {
            "theme": "default",
            "compact_cards": true
          },
          "status": {
            "type": "kanban",
            "workflow": "default_kanban",
            "domain_profile": "delivery"
          },
          "board_type": "kanban",
          "project_architecture_layers": ["backend", "frontend", "integration"],
          "project_architecture_source_types": ["api", "queue"]
        }
        $json$::jsonb,
        $json$
        {
          "type": "kanban",
          "workflow": "default_kanban",
          "domain_profile": "delivery"
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000012'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban Release Readiness',
        NULL,
        'Board template for release coordination and launch readiness.',
        'Useful for pre-release checkpoints, rollout coordination and readiness tracking.',
        $json$
        {
          "title": "Release Readiness",
          "comment": "Release coordination workflow with explicit readiness checkpoints.",
          "board_style": {
            "layout": "kanban",
            "density": "comfortable",
            "release_view": true
          },
          "personal_style": {
            "theme": "release",
            "highlight_risks": true
          },
          "status": {
            "type": "kanban",
            "workflow": "release_management",
            "domain_profile": "delivery",
            "release_focus": true
          },
          "board_type": "kanban",
          "project_architecture_layers": ["backend", "integration", "security"],
          "project_architecture_source_types": ["api", "webhook"]
        }
        $json$::jsonb,
        $json$
        {
          "type": "kanban",
          "workflow": "release_management",
          "domain_profile": "delivery",
          "release_focus": true
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000013'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban DWH Pipeline Board',
        NULL,
        'Board template for ETL/ELT, marts and analytical warehouse delivery.',
        'Matches the DWH workflow and helps bootstrap data-platform execution boards.',
        $json$
        {
          "title": "DWH Pipeline",
          "comment": "Warehouse workflow covering ingestion, modeling, quality and release stages.",
          "board_style": {
            "layout": "kanban",
            "density": "compact",
            "data_ops_view": true
          },
          "personal_style": {
            "theme": "data",
            "compact_cards": true
          },
          "status": {
            "type": "kanban",
            "workflow": "dwh_pipeline",
            "domain_profile": "dwh",
            "dwh_stage": "transform_and_model"
          },
          "board_type": "kanban",
          "project_architecture_layers": ["dwh", "analytics", "integration", "storage"],
          "project_architecture_source_types": ["etl", "elt"]
        }
        $json$::jsonb,
        $json$
        {
          "type": "kanban",
          "workflow": "dwh_pipeline",
          "domain_profile": "dwh",
          "dwh_stage": "transform_and_model"
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000014'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban Incident Triage Board',
        NULL,
        'Board template for support queues and incident response.',
        'Helps teams structure incoming issues, triage, investigation and recovery work.',
        $json$
        {
          "title": "Incident Triage",
          "comment": "Operational board for support queues, incident triage and recovery tracking.",
          "board_style": {
            "layout": "kanban",
            "density": "compact",
            "incident_view": true
          },
          "personal_style": {
            "theme": "support",
            "triage_cards": true
          },
          "status": {
            "type": "kanban",
            "workflow": "incident_response",
            "domain_profile": "support",
            "triage": true
          },
          "board_type": "kanban",
          "project_architecture_layers": ["backend", "security", "integration"],
          "project_architecture_source_types": ["alert", "webhook"]
        }
        $json$::jsonb,
        $json$
        {
          "type": "kanban",
          "workflow": "incident_response",
          "domain_profile": "support",
          "triage": true
        }
        $json$::jsonb
    )
ON CONFLICT (id) DO UPDATE
SET author_id = EXCLUDED.author_id,
    name = EXCLUDED.name,
    who_can_use = EXCLUDED.who_can_use,
    description = EXCLUDED.description,
    comment = EXCLUDED.comment,
    structure = EXCLUDED.structure,
    status = EXCLUDED.status;

INSERT INTO column_template (id, author_id, name, who_can_use, description, comment, structure, status)
VALUES
    (
        '19000000-0000-0000-0000-000000000021'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban Backlog',
        NULL,
        'Incoming work waiting for prioritization.',
        'Use as the default intake column for unplanned work.',
        $json$
        {
          "title": "Backlog",
          "comment": "Incoming work waiting for prioritization.",
          "color": { "hex": "#94A3B8" },
          "status": {
            "phase": "backlog",
            "workflow": "default_kanban",
            "is_backlog": true
          },
          "board_type": "kanban"
        }
        $json$::jsonb,
        $json$
        {
          "phase": "backlog",
          "workflow": "default_kanban",
          "is_backlog": true
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000022'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban Planned',
        NULL,
        'Committed work prepared for execution.',
        'Useful as a pre-start column for scoped and scheduled items.',
        $json$
        {
          "title": "Planned",
          "comment": "Committed work prepared for execution.",
          "color": { "hex": "#60A5FA" },
          "status": {
            "phase": "planned",
            "workflow": "default_kanban"
          },
          "board_type": "kanban"
        }
        $json$::jsonb,
        $json$
        {
          "phase": "planned",
          "workflow": "default_kanban"
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000023'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban In Progress',
        NULL,
        'Active implementation work.',
        'Use for items currently being developed or executed.',
        $json$
        {
          "title": "In Progress",
          "comment": "Active implementation work.",
          "color": { "hex": "#F59E0B" },
          "status": {
            "phase": "in_progress",
            "workflow": "default_kanban",
            "wip_limit": 5
          },
          "board_type": "kanban"
        }
        $json$::jsonb,
        $json$
        {
          "phase": "in_progress",
          "workflow": "default_kanban",
          "wip_limit": 5
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000024'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban Review',
        NULL,
        'Peer review or approval stage.',
        'Works well for code review, design review or stakeholder approval.',
        $json$
        {
          "title": "Review",
          "comment": "Peer review or approval stage.",
          "color": { "hex": "#A78BFA" },
          "status": {
            "phase": "review",
            "workflow": "default_kanban"
          },
          "board_type": "kanban"
        }
        $json$::jsonb,
        $json$
        {
          "phase": "review",
          "workflow": "default_kanban"
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000025'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban QA',
        NULL,
        'Testing and verification stage.',
        'Use for manual QA, regression checks or acceptance verification.',
        $json$
        {
          "title": "QA",
          "comment": "Testing and verification stage.",
          "color": { "hex": "#14B8A6" },
          "status": {
            "phase": "qa",
            "workflow": "default_kanban"
          },
          "board_type": "kanban"
        }
        $json$::jsonb,
        $json$
        {
          "phase": "qa",
          "workflow": "default_kanban"
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000026'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban Blocked',
        NULL,
        'Work that cannot move forward without an unblocker.',
        'Use for dependencies, waiting states and blocked execution.',
        $json$
        {
          "title": "Blocked",
          "comment": "Work blocked by dependencies or unresolved issues.",
          "color": { "hex": "#FB7185" },
          "status": {
            "phase": "blocked",
            "workflow": "default_kanban",
            "collapsed": false
          },
          "board_type": "kanban"
        }
        $json$::jsonb,
        $json$
        {
          "phase": "blocked",
          "workflow": "default_kanban",
          "collapsed": false
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000027'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban Done',
        NULL,
        'Completed work.',
        'Marks items that are finished and ready to be archived or reported.',
        $json$
        {
          "title": "Done",
          "comment": "Completed work ready for archive or reporting.",
          "color": { "hex": "#22C55E" },
          "status": {
            "phase": "done",
            "workflow": "default_kanban",
            "is_done": true
          },
          "board_type": "kanban"
        }
        $json$::jsonb,
        $json$
        {
          "phase": "done",
          "workflow": "default_kanban",
          "is_done": true
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000028'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban DWH Validate',
        NULL,
        'DWH validation and quality control stage.',
        'Use for schema checks, data quality validation and test runs.',
        $json$
        {
          "title": "Validate",
          "comment": "Schema checks, data-quality validation and test runs.",
          "color": { "hex": "#38BDF8" },
          "status": {
            "phase": "quality",
            "workflow": "dwh_pipeline",
            "wip_limit": 3
          },
          "board_type": "kanban",
          "project_architecture_layers": ["dwh", "analytics"]
        }
        $json$::jsonb,
        $json$
        {
          "phase": "quality",
          "workflow": "dwh_pipeline",
          "wip_limit": 3
        }
        $json$::jsonb
    ),
    (
        '19000000-0000-0000-0000-000000000029'::uuid,
        '00000000-0000-0000-0000-000000000001'::uuid,
        'FlexiKanban DWH Monitoring',
        NULL,
        'Observability and warehouse support stage.',
        'Useful for post-release monitoring, incidents and data-product support.',
        $json$
        {
          "title": "Monitoring",
          "comment": "Observability, alerts and post-release warehouse support.",
          "color": { "hex": "#34D399" },
          "status": {
            "phase": "observability",
            "workflow": "dwh_pipeline"
          },
          "board_type": "kanban",
          "project_architecture_layers": ["dwh", "analytics", "integration"]
        }
        $json$::jsonb,
        $json$
        {
          "phase": "observability",
          "workflow": "dwh_pipeline"
        }
        $json$::jsonb
    )
ON CONFLICT (id) DO UPDATE
SET author_id = EXCLUDED.author_id,
    name = EXCLUDED.name,
    who_can_use = EXCLUDED.who_can_use,
    description = EXCLUDED.description,
    comment = EXCLUDED.comment,
    structure = EXCLUDED.structure,
    status = EXCLUDED.status;
