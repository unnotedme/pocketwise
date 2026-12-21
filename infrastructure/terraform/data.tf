# Customer-managed key for the database, secrets, logs and (once the API's KMS cipher exists) bank tokens.
resource "aws_kms_key" "data" {
  description         = "${local.name} data encryption"
  enable_key_rotation = true
}

resource "aws_kms_alias" "data" {
  name          = "alias/${local.name}-data"
  target_key_id = aws_kms_key.data.key_id
}

resource "aws_db_subnet_group" "main" {
  name       = local.name
  subnet_ids = aws_subnet.private[*].id
}

resource "aws_db_parameter_group" "main" {
  name   = local.name
  family = "postgres17"
  parameter {
    name  = "rds.force_ssl"
    value = "1"
  }
  # Never log statement text: it can contain financial data.
  parameter {
    name  = "log_statement"
    value = "none"
  }
}

resource "aws_db_instance" "main" {
  identifier                    = local.name
  engine                        = "postgres"
  engine_version                = "17"
  instance_class                = var.db_instance_class
  allocated_storage             = 20
  max_allocated_storage         = 200
  storage_encrypted             = true
  kms_key_id                    = aws_kms_key.data.arn
  db_name                       = "pocketwise"
  username                      = "pocketwise"
  manage_master_user_password   = true # password lives in Secrets Manager, never in state or code
  master_user_secret_kms_key_id = aws_kms_key.data.arn
  db_subnet_group_name          = aws_db_subnet_group.main.name
  vpc_security_group_ids        = [aws_security_group.db.id]
  parameter_group_name          = aws_db_parameter_group.main.name
  publicly_accessible           = false
  multi_az                      = var.environment == "production"
  backup_retention_period       = 14
  deletion_protection           = true
  skip_final_snapshot           = false
  final_snapshot_identifier     = "${local.name}-final"
  auto_minor_version_upgrade    = true
  performance_insights_enabled  = true
  performance_insights_kms_key_id = aws_kms_key.data.arn
}

# Application secrets: created empty here, values set out of band (console/CLI), never in Terraform or git.
locals {
  api_secret_names = [
    "POCKETWISE_JWT_SECRET",
    "POCKETWISE_AUDIT_IP_SALT",
    "POCKETWISE_BANK_TOKEN_KEY",
    "RESEND_API_KEY",
    "FCM_SERVICE_ACCOUNT_JSON",
    "WEB_PUSH_VAPID_PRIVATE_KEY",
    "PLAID_SECRET",
  ]
}

resource "aws_secretsmanager_secret" "api" {
  for_each   = toset(local.api_secret_names)
  name       = "${local.name}/api/${each.value}"
  kms_key_id = aws_kms_key.data.arn
}
