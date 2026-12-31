resource "aws_ecs_cluster" "main" {
  name = local.name
  setting {
    name  = "containerInsights"
    value = "enabled"
  }
}

resource "aws_service_discovery_http_namespace" "internal" {
  name = "pocketwise.internal"
}

resource "aws_cloudwatch_log_group" "api" {
  name              = "/pocketwise/${var.environment}/api"
  retention_in_days = 30
  kms_key_id        = aws_kms_key.data.arn
}

resource "aws_cloudwatch_log_group" "web" {
  name              = "/pocketwise/${var.environment}/web"
  retention_in_days = 30
  kms_key_id        = aws_kms_key.data.arn
}

data "aws_iam_policy_document" "ecs_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }
  }
}

# Execution role: pulls images and reads exactly the secrets the API needs.
resource "aws_iam_role" "execution" {
  name               = "${local.name}-execution"
  assume_role_policy = data.aws_iam_policy_document.ecs_assume.json
}

resource "aws_iam_role_policy_attachment" "execution" {
  role       = aws_iam_role.execution.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

data "aws_iam_policy_document" "secrets" {
  statement {
    actions   = ["secretsmanager:GetSecretValue"]
    resources = concat([for s in aws_secretsmanager_secret.api : s.arn], [aws_db_instance.main.master_user_secret[0].secret_arn])
  }
  statement {
    actions   = ["kms:Decrypt"]
    resources = [aws_kms_key.data.arn]
  }
}

resource "aws_iam_role_policy" "execution_secrets" {
  role   = aws_iam_role.execution.id
  policy = data.aws_iam_policy_document.secrets.json
}

# Task roles: what the running containers may do. The API may only encrypt and decrypt bank tokens (below); web nothing.
resource "aws_iam_role" "api_task" {
  name               = "${local.name}-api-task"
  assume_role_policy = data.aws_iam_policy_document.ecs_assume.json
}

data "aws_iam_policy_document" "bank_tokens" {
  statement {
    actions   = ["kms:Encrypt", "kms:Decrypt"]
    resources = [aws_kms_key.data.arn]
    # Only with the context the API's token cipher sets, so this role can't decrypt anything else under the key.
    condition {
      test     = "Null"
      variable = "kms:EncryptionContext:pocketwise.connection"
      values   = ["false"]
    }
  }
}

resource "aws_iam_role_policy" "api_bank_tokens" {
  role   = aws_iam_role.api_task.id
  policy = data.aws_iam_policy_document.bank_tokens.json
}

resource "aws_iam_role" "web_task" {
  name               = "${local.name}-web-task"
  assume_role_policy = data.aws_iam_policy_document.ecs_assume.json
}

locals {
  db_secret = aws_db_instance.main.master_user_secret[0].secret_arn
}

resource "aws_ecs_task_definition" "api" {
  family                   = "${local.name}-api"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = 512
  memory                   = 1024
  execution_role_arn       = aws_iam_role.execution.arn
  task_role_arn            = aws_iam_role.api_task.arn
  runtime_platform {
    cpu_architecture        = "ARM64"
    operating_system_family = "LINUX"
  }
  container_definitions = jsonencode([{
    name         = "api"
    image        = var.api_image
    essential    = true
    portMappings = [{ name = "api", containerPort = 8080, protocol = "tcp" }]
    readonlyRootFilesystem = true
    mountPoints  = [{ sourceVolume = "tmp", containerPath = "/tmp" }]
    environment = [
      { name = "SPRING_PROFILES_ACTIVE", value = "prod" },
      { name = "POCKETWISE_DB_URL", value = "jdbc:postgresql://${aws_db_instance.main.address}:5432/pocketwise?sslmode=require" },
      { name = "POCKETWISE_DB_USERNAME", value = "pocketwise" },
      { name = "POCKETWISE_WEB_BASE_URL", value = "https://${var.domain_name}" },
      { name = "POCKETWISE_CORS_ALLOWED_ORIGINS", value = "https://${var.domain_name}" },
      { name = "POCKETWISE_COOKIE_SECURE", value = "true" },
      { name = "POCKETWISE_EMAIL_PROVIDER", value = "resend" },
      # Bank linking is off until plaid_client_id is set (see docs/development/BANK_CONNECTIVITY.md).
      { name = "POCKETWISE_BANK_PROVIDER", value = var.plaid_client_id == "" ? "none" : "plaid" },
      { name = "POCKETWISE_BANK_CIPHER", value = "kms" },
      { name = "POCKETWISE_BANK_KMS_KEY_ID", value = aws_kms_key.data.arn },
      { name = "PLAID_CLIENT_ID", value = var.plaid_client_id },
      { name = "PLAID_ENV", value = var.plaid_env },
      { name = "PLAID_WEBHOOK_URL", value = "https://${var.domain_name}/api/v1/webhooks/plaid" },
    ]
    secrets = concat(
      [{ name = "POCKETWISE_DB_PASSWORD", valueFrom = "${local.db_secret}:password::" }],
      [for n in local.api_secret_names : { name = n, valueFrom = aws_secretsmanager_secret.api[n].arn }],
    )
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.api.name
        awslogs-region        = var.region
        awslogs-stream-prefix = "api"
      }
    }
  }])
  volume { name = "tmp" }
}

resource "aws_ecs_task_definition" "web" {
  family                   = "${local.name}-web"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = 256
  memory                   = 512
  execution_role_arn       = aws_iam_role.execution.arn
  task_role_arn            = aws_iam_role.web_task.arn
  runtime_platform {
    cpu_architecture        = "ARM64"
    operating_system_family = "LINUX"
  }
  container_definitions = jsonencode([{
    name         = "web"
    image        = var.web_image
    essential    = true
    portMappings = [{ name = "web", containerPort = 3000, protocol = "tcp" }]
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.web.name
        awslogs-region        = var.region
        awslogs-stream-prefix = "web"
      }
    }
  }])
}

resource "aws_ecs_service" "api" {
  name            = "api"
  cluster         = aws_ecs_cluster.main.id
  task_definition = aws_ecs_task_definition.api.arn
  desired_count   = var.api_desired_count
  launch_type     = "FARGATE"
  network_configuration {
    subnets         = aws_subnet.private[*].id
    security_groups = [aws_security_group.api.id]
  }
  service_connect_configuration {
    enabled   = true
    namespace = aws_service_discovery_http_namespace.internal.arn
    service {
      port_name = "api"
      client_alias {
        dns_name = "api.pocketwise.internal"
        port     = 8080
      }
    }
  }
  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }
}

resource "aws_ecs_service" "web" {
  name            = "web"
  cluster         = aws_ecs_cluster.main.id
  task_definition = aws_ecs_task_definition.web.arn
  desired_count   = var.web_desired_count
  launch_type     = "FARGATE"
  network_configuration {
    subnets         = aws_subnet.private[*].id
    security_groups = [aws_security_group.web.id]
  }
  service_connect_configuration {
    enabled   = true
    namespace = aws_service_discovery_http_namespace.internal.arn
  }
  load_balancer {
    target_group_arn = aws_lb_target_group.web.arn
    container_name   = "web"
    container_port   = 3000
  }
  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }
  depends_on = [aws_lb_listener.https]
}
