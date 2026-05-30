COMMENT ON COLUMN "project_template"."structure" IS 'JSON со структурой проекта, досок, колонок, задач и архитектурными сигналами для рекомендаций.';
COMMENT ON COLUMN "kanban_template"."structure" IS 'JSON со структурой доски, колонок, задач и базовых настроек.';
COMMENT ON COLUMN "column_template"."structure" IS 'JSON со структурой колонки, задач и ее визуальными настройками.';

UPDATE project_template
SET structure = $json$
{
  "title": "Standard Delivery Project",
  "comment": "Delivery workflow for product or feature execution.",
  "board_style": {
    "layout": "kanban",
    "density": "comfortable",
    "theme": "default"
  },
  "task_reminder_frequency": "weekly",
  "architecture_layers": [
    "backend",
    "frontend",
    "integration"
  ],
  "architecture_source_types": [
    "api",
    "queue"
  ],
  "boards": [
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
      "columns": [
        {
          "title": "Backlog",
          "comment": "Incoming work waiting for prioritization.",
          "color": {
            "hex": "#94A3B8"
          },
          "status": {
            "phase": "backlog",
            "workflow": "default_kanban",
            "is_backlog": true
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Collect intake context",
              "comment": "Capture goal, scope and delivery constraints.",
              "priority": "medium"
            }
          ]
        },
        {
          "title": "In Progress",
          "comment": "Active implementation work.",
          "color": {
            "hex": "#F59E0B"
          },
          "status": {
            "phase": "in_progress",
            "workflow": "default_kanban",
            "wip_limit": 5
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Implement change",
              "description": "Deliver the scoped backend and frontend updates.",
              "priority": "high"
            }
          ]
        },
        {
          "title": "Review",
          "comment": "Peer review or approval stage.",
          "color": {
            "hex": "#A78BFA"
          },
          "status": {
            "phase": "review",
            "workflow": "default_kanban"
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Peer review and sign-off",
              "comment": "Validate acceptance criteria and rollout notes.",
              "priority": "medium"
            }
          ]
        },
        {
          "title": "Done",
          "comment": "Completed work ready for archive or reporting.",
          "color": {
            "hex": "#22C55E"
          },
          "status": {
            "phase": "done",
            "workflow": "default_kanban",
            "is_done": true
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": []
        }
      ]
    },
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
      "columns": [
        {
          "title": "Ready for Launch",
          "comment": "Items cleared for release execution.",
          "color": {
            "hex": "#60A5FA"
          },
          "status": {
            "phase": "planned",
            "workflow": "default_kanban"
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Confirm implementation slot",
              "comment": "Align owner, estimate and release window.",
              "priority": "medium"
            }
          ]
        },
        {
          "title": "Blocked",
          "comment": "Work blocked by dependencies or unresolved issues.",
          "color": {
            "hex": "#FB7185"
          },
          "status": {
            "phase": "blocked",
            "workflow": "default_kanban",
            "collapsed": false
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Wait for dependency owner",
              "comment": "Track unblocker and expected ETA.",
              "priority": "high"
            }
          ]
        },
        {
          "title": "Released",
          "comment": "Release activities completed and communicated.",
          "color": {
            "hex": "#22C55E"
          },
          "status": {
            "phase": "done",
            "workflow": "default_kanban",
            "is_done": true
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": []
        }
      ]
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000001'::uuid;

UPDATE project_template
SET structure = $json$
{
  "title": "Product Discovery Project",
  "comment": "Discovery workflow for research, validation and product shaping.",
  "board_style": {
    "layout": "kanban",
    "density": "comfortable",
    "theme": "discovery"
  },
  "task_reminder_frequency": "weekly",
  "architecture_layers": [
    "frontend",
    "analytics"
  ],
  "architecture_source_types": [
    "research",
    "feedback"
  ],
  "boards": [
    {
      "title": "Discovery Loop",
      "comment": "Research and validation workflow for product hypotheses.",
      "board_style": {
        "layout": "kanban",
        "density": "comfortable",
        "discovery_view": true
      },
      "personal_style": {
        "theme": "discovery",
        "highlight_learning": true
      },
      "status": {
        "type": "kanban",
        "workflow": "discovery_loop",
        "domain_profile": "discovery"
      },
      "board_type": "kanban",
      "columns": [
        {
          "title": "Hypotheses",
          "comment": "Ideas and assumptions to validate.",
          "color": {
            "hex": "#94A3B8"
          },
          "status": {
            "phase": "hypothesis",
            "workflow": "discovery_loop",
            "is_backlog": true
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Frame hypothesis",
              "comment": "State target user problem and expected outcome.",
              "priority": "medium"
            }
          ]
        },
        {
          "title": "Research",
          "comment": "Interviews, prototypes and validation work.",
          "color": {
            "hex": "#60A5FA"
          },
          "status": {
            "phase": "research",
            "workflow": "discovery_loop"
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Run discovery interview",
              "comment": "Collect qualitative feedback from target users.",
              "priority": "medium"
            }
          ]
        },
        {
          "title": "Insights",
          "comment": "Synthesized learning and decisions.",
          "color": {
            "hex": "#A78BFA"
          },
          "status": {
            "phase": "insight",
            "workflow": "discovery_loop"
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Summarize findings",
              "comment": "Document key learnings and decision signals.",
              "priority": "medium"
            }
          ]
        },
        {
          "title": "Validated",
          "comment": "Hypotheses accepted or rejected.",
          "color": {
            "hex": "#22C55E"
          },
          "status": {
            "phase": "validated",
            "workflow": "discovery_loop",
            "is_done": true
          },
          "group_key": "default",
          "board_type": "kanban"
        }
      ]
    },
    {
      "title": "Experiment Backlog",
      "comment": "Queue of follow-up experiments and next validation bets.",
      "board_style": {
        "layout": "kanban",
        "density": "comfortable",
        "discovery_view": true
      },
      "personal_style": {
        "theme": "discovery",
        "compact_cards": true
      },
      "status": {
        "type": "kanban",
        "workflow": "discovery_loop",
        "domain_profile": "discovery"
      },
      "board_type": "kanban",
      "columns": [
        {
          "title": "Queued",
          "comment": "Experiments waiting for prioritization.",
          "color": {
            "hex": "#94A3B8"
          },
          "status": {
            "phase": "queued",
            "workflow": "discovery_loop",
            "is_backlog": true
          },
          "group_key": "default",
          "board_type": "kanban"
        },
        {
          "title": "Ready",
          "comment": "Experiments scoped and ready to run.",
          "color": {
            "hex": "#60A5FA"
          },
          "status": {
            "phase": "ready",
            "workflow": "discovery_loop"
          },
          "group_key": "default",
          "board_type": "kanban"
        },
        {
          "title": "Archived",
          "comment": "Completed or discarded experiments.",
          "color": {
            "hex": "#22C55E"
          },
          "status": {
            "phase": "archived",
            "workflow": "discovery_loop",
            "is_done": true
          },
          "group_key": "default",
          "board_type": "kanban"
        }
      ]
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000002'::uuid;

UPDATE project_template
SET structure = $json$
{
  "title": "DWH Delivery Project",
  "comment": "DWH workflow for pipelines, marts, data quality and release support.",
  "board_style": {
    "layout": "kanban",
    "density": "comfortable",
    "theme": "data"
  },
  "task_reminder_frequency": "daily",
  "architecture_layers": [
    "dwh",
    "analytics",
    "integration",
    "storage"
  ],
  "architecture_source_types": [
    "etl",
    "elt"
  ],
  "boards": [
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
      "columns": [
        {
          "title": "Backlog",
          "comment": "Incoming work waiting for prioritization.",
          "color": {
            "hex": "#94A3B8"
          },
          "status": {
            "phase": "backlog",
            "workflow": "dwh_pipeline",
            "is_backlog": true
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Collect intake context",
              "comment": "Capture goal, scope and delivery constraints.",
              "priority": "medium"
            }
          ]
        },
        {
          "title": "Extract",
          "comment": "Source extraction and raw ingest execution.",
          "color": {
            "hex": "#60A5FA"
          },
          "status": {
            "phase": "extract",
            "workflow": "dwh_pipeline"
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Wire source ingestion",
              "comment": "Configure extraction jobs and landing tables.",
              "priority": "high"
            }
          ]
        },
        {
          "title": "Load",
          "comment": "Landing-to-warehouse load execution.",
          "color": {
            "hex": "#F59E0B"
          },
          "status": {
            "phase": "load",
            "workflow": "dwh_pipeline"
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Deliver incremental load",
              "comment": "Load new partitions into the warehouse.",
              "priority": "high"
            }
          ]
        },
        {
          "title": "Validate",
          "comment": "Schema checks, data-quality validation and test runs.",
          "color": {
            "hex": "#38BDF8"
          },
          "status": {
            "phase": "quality",
            "workflow": "dwh_pipeline",
            "wip_limit": 3
          },
          "group_key": "default",
          "board_type": "kanban",
          "project_architecture_layers": [
            "dwh",
            "analytics"
          ],
          "tasks": [
            {
              "title": "Run warehouse quality checks",
              "comment": "Validate freshness, nullability and aggregates.",
              "priority": "high"
            }
          ]
        },
        {
          "title": "Done",
          "comment": "Completed work ready for archive or reporting.",
          "color": {
            "hex": "#22C55E"
          },
          "status": {
            "phase": "done",
            "workflow": "dwh_pipeline",
            "is_done": true
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": []
        }
      ]
    },
    {
      "title": "Warehouse Monitoring",
      "comment": "Post-release observability and support flow for data products.",
      "board_style": {
        "layout": "kanban",
        "density": "compact",
        "data_ops_view": true
      },
      "personal_style": {
        "theme": "data",
        "highlight_alerts": true
      },
      "status": {
        "type": "kanban",
        "workflow": "dwh_pipeline",
        "domain_profile": "dwh"
      },
      "board_type": "kanban",
      "columns": [
        {
          "title": "Alerts",
          "comment": "New warehouse alerts and anomalies.",
          "color": {
            "hex": "#94A3B8"
          },
          "status": {
            "phase": "alert",
            "workflow": "dwh_pipeline",
            "is_backlog": true
          },
          "group_key": "default",
          "board_type": "kanban"
        },
        {
          "title": "Investigating",
          "comment": "Active root-cause analysis.",
          "color": {
            "hex": "#F59E0B"
          },
          "status": {
            "phase": "investigating",
            "workflow": "dwh_pipeline"
          },
          "group_key": "default",
          "board_type": "kanban"
        },
        {
          "title": "Stable",
          "comment": "Resolved incidents and stable pipelines.",
          "color": {
            "hex": "#22C55E"
          },
          "status": {
            "phase": "stable",
            "workflow": "dwh_pipeline",
            "is_done": true
          },
          "group_key": "default",
          "board_type": "kanban"
        }
      ]
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000003'::uuid;

UPDATE project_template
SET structure = $json$
{
  "title": "Incident & Support Project",
  "comment": "Operational workflow for support queues, incidents and service follow-up.",
  "board_style": {
    "layout": "kanban",
    "density": "compact",
    "theme": "support"
  },
  "task_reminder_frequency": "daily",
  "architecture_layers": [
    "backend",
    "security",
    "integration"
  ],
  "architecture_source_types": [
    "webhook",
    "alert"
  ],
  "boards": [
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
      "columns": [
        {
          "title": "Incoming",
          "comment": "New support requests and alerts.",
          "color": {
            "hex": "#94A3B8"
          },
          "status": {
            "phase": "incoming",
            "workflow": "incident_response",
            "is_backlog": true
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Capture first signal",
              "comment": "Record impact, severity and source alert.",
              "priority": "high"
            }
          ]
        },
        {
          "title": "Investigating",
          "comment": "Active diagnosis and coordination.",
          "color": {
            "hex": "#F59E0B"
          },
          "status": {
            "phase": "investigating",
            "workflow": "incident_response"
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Assess blast radius",
              "comment": "Confirm affected systems and customer scope.",
              "priority": "high"
            }
          ]
        },
        {
          "title": "Mitigating",
          "comment": "Recovery steps in progress.",
          "color": {
            "hex": "#FB7185"
          },
          "status": {
            "phase": "mitigating",
            "workflow": "incident_response"
          },
          "group_key": "default",
          "board_type": "kanban",
          "tasks": [
            {
              "title": "Execute mitigation plan",
              "comment": "Apply rollback or operational workaround.",
              "priority": "high"
            }
          ]
        },
        {
          "title": "Resolved",
          "comment": "Incidents restored and awaiting follow-up.",
          "color": {
            "hex": "#22C55E"
          },
          "status": {
            "phase": "resolved",
            "workflow": "incident_response",
            "is_done": true
          },
          "group_key": "default",
          "tasks": [
            {
              "title": "Prepare incident summary",
              "comment": "Share resolution and next actions.",
              "done": true
            }
          ],
          "board_type": "kanban"
        }
      ]
    },
    {
      "title": "Postmortem",
      "comment": "Follow-up workflow for incident review and operational learning.",
      "board_style": {
        "layout": "kanban",
        "density": "compact",
        "incident_view": true
      },
      "personal_style": {
        "theme": "support",
        "compact_cards": true
      },
      "status": {
        "type": "kanban",
        "workflow": "incident_response",
        "domain_profile": "support"
      },
      "board_type": "kanban",
      "columns": [
        {
          "title": "Draft",
          "comment": "Initial incident write-up in progress.",
          "color": {
            "hex": "#94A3B8"
          },
          "status": {
            "phase": "draft",
            "workflow": "incident_response"
          },
          "group_key": "default",
          "board_type": "kanban"
        },
        {
          "title": "Review",
          "comment": "Stakeholder review and action approval.",
          "color": {
            "hex": "#A78BFA"
          },
          "status": {
            "phase": "review",
            "workflow": "incident_response"
          },
          "group_key": "default",
          "board_type": "kanban"
        },
        {
          "title": "Published",
          "comment": "Postmortem shared and actions tracked.",
          "color": {
            "hex": "#22C55E"
          },
          "status": {
            "phase": "published",
            "workflow": "incident_response",
            "is_done": true
          },
          "group_key": "default",
          "board_type": "kanban"
        }
      ]
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000004'::uuid;

UPDATE kanban_template
SET structure = $json$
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
  "columns": [
    {
      "title": "Backlog",
      "comment": "Incoming work waiting for prioritization.",
      "color": {
        "hex": "#94A3B8"
      },
      "status": {
        "phase": "backlog",
        "workflow": "default_kanban",
        "is_backlog": true
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": [
        {
          "title": "Collect intake context",
          "comment": "Capture goal, scope and delivery constraints.",
          "priority": "medium"
        }
      ]
    },
    {
      "title": "In Progress",
      "comment": "Active implementation work.",
      "color": {
        "hex": "#F59E0B"
      },
      "status": {
        "phase": "in_progress",
        "workflow": "default_kanban",
        "wip_limit": 5
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": [
        {
          "title": "Implement change",
          "description": "Deliver the scoped backend and frontend updates.",
          "priority": "high"
        }
      ]
    },
    {
      "title": "Review",
      "comment": "Peer review or approval stage.",
      "color": {
        "hex": "#A78BFA"
      },
      "status": {
        "phase": "review",
        "workflow": "default_kanban"
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": [
        {
          "title": "Peer review and sign-off",
          "comment": "Validate acceptance criteria and rollout notes.",
          "priority": "medium"
        }
      ]
    },
    {
      "title": "Done",
      "comment": "Completed work ready for archive or reporting.",
      "color": {
        "hex": "#22C55E"
      },
      "status": {
        "phase": "done",
        "workflow": "default_kanban",
        "is_done": true
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": []
    }
  ],
  "project_architecture_layers": [
    "backend",
    "frontend",
    "integration"
  ],
  "project_architecture_source_types": [
    "api",
    "queue"
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000011'::uuid;

UPDATE kanban_template
SET structure = $json$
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
  "columns": [
    {
      "title": "Ready for Launch",
      "comment": "Items cleared for release execution.",
      "color": {
        "hex": "#60A5FA"
      },
      "status": {
        "phase": "planned",
        "workflow": "default_kanban"
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": [
        {
          "title": "Confirm implementation slot",
          "comment": "Align owner, estimate and release window.",
          "priority": "medium"
        }
      ]
    },
    {
      "title": "Blocked",
      "comment": "Work blocked by dependencies or unresolved issues.",
      "color": {
        "hex": "#FB7185"
      },
      "status": {
        "phase": "blocked",
        "workflow": "default_kanban",
        "collapsed": false
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": [
        {
          "title": "Wait for dependency owner",
          "comment": "Track unblocker and expected ETA.",
          "priority": "high"
        }
      ]
    },
    {
      "title": "Released",
      "comment": "Release activities completed and communicated.",
      "color": {
        "hex": "#22C55E"
      },
      "status": {
        "phase": "done",
        "workflow": "default_kanban",
        "is_done": true
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": []
    }
  ],
  "project_architecture_layers": [
    "backend",
    "integration",
    "security"
  ],
  "project_architecture_source_types": [
    "api",
    "webhook"
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000012'::uuid;

UPDATE kanban_template
SET structure = $json$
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
  "columns": [
    {
      "title": "Backlog",
      "comment": "Incoming work waiting for prioritization.",
      "color": {
        "hex": "#94A3B8"
      },
      "status": {
        "phase": "backlog",
        "workflow": "dwh_pipeline",
        "is_backlog": true
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": [
        {
          "title": "Collect intake context",
          "comment": "Capture goal, scope and delivery constraints.",
          "priority": "medium"
        }
      ]
    },
    {
      "title": "Extract",
      "comment": "Source extraction and raw ingest execution.",
      "color": {
        "hex": "#60A5FA"
      },
      "status": {
        "phase": "extract",
        "workflow": "dwh_pipeline"
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": [
        {
          "title": "Wire source ingestion",
          "comment": "Configure extraction jobs and landing tables.",
          "priority": "high"
        }
      ]
    },
    {
      "title": "Load",
      "comment": "Landing-to-warehouse load execution.",
      "color": {
        "hex": "#F59E0B"
      },
      "status": {
        "phase": "load",
        "workflow": "dwh_pipeline"
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": [
        {
          "title": "Deliver incremental load",
          "comment": "Load new partitions into the warehouse.",
          "priority": "high"
        }
      ]
    },
    {
      "title": "Validate",
      "comment": "Schema checks, data-quality validation and test runs.",
      "color": {
        "hex": "#38BDF8"
      },
      "status": {
        "phase": "quality",
        "workflow": "dwh_pipeline",
        "wip_limit": 3
      },
      "group_key": "default",
      "board_type": "kanban",
      "project_architecture_layers": [
        "dwh",
        "analytics"
      ],
      "tasks": [
        {
          "title": "Run warehouse quality checks",
          "comment": "Validate freshness, nullability and aggregates.",
          "priority": "high"
        }
      ]
    },
    {
      "title": "Done",
      "comment": "Completed work ready for archive or reporting.",
      "color": {
        "hex": "#22C55E"
      },
      "status": {
        "phase": "done",
        "workflow": "dwh_pipeline",
        "is_done": true
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": []
    }
  ],
  "project_architecture_layers": [
    "dwh",
    "analytics",
    "integration",
    "storage"
  ],
  "project_architecture_source_types": [
    "etl",
    "elt"
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000013'::uuid;

UPDATE kanban_template
SET structure = $json$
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
  "columns": [
    {
      "title": "Incoming",
      "comment": "New support requests and alerts.",
      "color": {
        "hex": "#94A3B8"
      },
      "status": {
        "phase": "incoming",
        "workflow": "incident_response",
        "is_backlog": true
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": [
        {
          "title": "Capture first signal",
          "comment": "Record impact, severity and source alert.",
          "priority": "high"
        }
      ]
    },
    {
      "title": "Investigating",
      "comment": "Active diagnosis and coordination.",
      "color": {
        "hex": "#F59E0B"
      },
      "status": {
        "phase": "investigating",
        "workflow": "incident_response"
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": [
        {
          "title": "Assess blast radius",
          "comment": "Confirm affected systems and customer scope.",
          "priority": "high"
        }
      ]
    },
    {
      "title": "Mitigating",
      "comment": "Recovery steps in progress.",
      "color": {
        "hex": "#FB7185"
      },
      "status": {
        "phase": "mitigating",
        "workflow": "incident_response"
      },
      "group_key": "default",
      "board_type": "kanban",
      "tasks": [
        {
          "title": "Execute mitigation plan",
          "comment": "Apply rollback or operational workaround.",
          "priority": "high"
        }
      ]
    },
    {
      "title": "Resolved",
      "comment": "Incidents restored and awaiting follow-up.",
      "color": {
        "hex": "#22C55E"
      },
      "status": {
        "phase": "resolved",
        "workflow": "incident_response",
        "is_done": true
      },
      "group_key": "default",
      "tasks": [
        {
          "title": "Prepare incident summary",
          "comment": "Share resolution and next actions.",
          "done": true
        }
      ],
      "board_type": "kanban"
    }
  ],
  "project_architecture_layers": [
    "backend",
    "security",
    "integration"
  ],
  "project_architecture_source_types": [
    "alert",
    "webhook"
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000014'::uuid;

UPDATE column_template
SET structure = $json$
{
  "title": "Backlog",
  "comment": "Incoming work waiting for prioritization.",
  "color": {
    "hex": "#94A3B8"
  },
  "status": {
    "phase": "backlog",
    "workflow": "default_kanban",
    "is_backlog": true
  },
  "group_key": "default",
  "board_type": "kanban",
  "tasks": [
    {
      "title": "Collect intake context",
      "comment": "Capture goal, scope and delivery constraints.",
      "priority": "medium"
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000021'::uuid;

UPDATE column_template
SET structure = $json$
{
  "title": "Planned",
  "comment": "Committed work prepared for execution.",
  "color": {
    "hex": "#60A5FA"
  },
  "status": {
    "phase": "planned",
    "workflow": "default_kanban"
  },
  "group_key": "default",
  "board_type": "kanban",
  "tasks": [
    {
      "title": "Confirm implementation slot",
      "comment": "Align owner, estimate and release window.",
      "priority": "medium"
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000022'::uuid;

UPDATE column_template
SET structure = $json$
{
  "title": "In Progress",
  "comment": "Active implementation work.",
  "color": {
    "hex": "#F59E0B"
  },
  "status": {
    "phase": "in_progress",
    "workflow": "default_kanban",
    "wip_limit": 5
  },
  "group_key": "default",
  "board_type": "kanban",
  "tasks": [
    {
      "title": "Implement change",
      "description": "Deliver the scoped backend and frontend updates.",
      "priority": "high"
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000023'::uuid;

UPDATE column_template
SET structure = $json$
{
  "title": "Review",
  "comment": "Peer review or approval stage.",
  "color": {
    "hex": "#A78BFA"
  },
  "status": {
    "phase": "review",
    "workflow": "default_kanban"
  },
  "group_key": "default",
  "board_type": "kanban",
  "tasks": [
    {
      "title": "Peer review and sign-off",
      "comment": "Validate acceptance criteria and rollout notes.",
      "priority": "medium"
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000024'::uuid;

UPDATE column_template
SET structure = $json$
{
  "title": "QA",
  "comment": "Testing and verification stage.",
  "color": {
    "hex": "#14B8A6"
  },
  "status": {
    "phase": "qa",
    "workflow": "default_kanban"
  },
  "group_key": "default",
  "board_type": "kanban",
  "tasks": [
    {
      "title": "Run regression checks",
      "comment": "Smoke critical paths before release.",
      "priority": "medium"
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000025'::uuid;

UPDATE column_template
SET structure = $json$
{
  "title": "Blocked",
  "comment": "Work blocked by dependencies or unresolved issues.",
  "color": {
    "hex": "#FB7185"
  },
  "status": {
    "phase": "blocked",
    "workflow": "default_kanban",
    "collapsed": false
  },
  "group_key": "default",
  "board_type": "kanban",
  "tasks": [
    {
      "title": "Wait for dependency owner",
      "comment": "Track unblocker and expected ETA.",
      "priority": "high"
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000026'::uuid;

UPDATE column_template
SET structure = $json$
{
  "title": "Done",
  "comment": "Completed work ready for archive or reporting.",
  "color": {
    "hex": "#22C55E"
  },
  "status": {
    "phase": "done",
    "workflow": "default_kanban",
    "is_done": true
  },
  "group_key": "default",
  "board_type": "kanban",
  "tasks": [
    {
      "title": "Publish release note",
      "comment": "Summarize outcome for stakeholders.",
      "done": true
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000027'::uuid;

UPDATE column_template
SET structure = $json$
{
  "title": "Validate",
  "comment": "Schema checks, data-quality validation and test runs.",
  "color": {
    "hex": "#38BDF8"
  },
  "status": {
    "phase": "quality",
    "workflow": "dwh_pipeline",
    "wip_limit": 3
  },
  "group_key": "default",
  "board_type": "kanban",
  "project_architecture_layers": [
    "dwh",
    "analytics"
  ],
  "tasks": [
    {
      "title": "Run warehouse quality checks",
      "comment": "Validate freshness, nullability and aggregates.",
      "priority": "high"
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000028'::uuid;

UPDATE column_template
SET structure = $json$
{
  "title": "Monitoring",
  "comment": "Observability, alerts and post-release warehouse support.",
  "color": {
    "hex": "#34D399"
  },
  "status": {
    "phase": "observability",
    "workflow": "dwh_pipeline"
  },
  "group_key": "default",
  "board_type": "kanban",
  "project_architecture_layers": [
    "dwh",
    "analytics",
    "integration"
  ],
  "tasks": [
    {
      "title": "Monitor post-release data freshness",
      "comment": "Watch alert noise and freshness lag after deploy.",
      "priority": "medium"
    }
  ]
}
$json$::jsonb
WHERE id = '19000000-0000-0000-0000-000000000029'::uuid;

