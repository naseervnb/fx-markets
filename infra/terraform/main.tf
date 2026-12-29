data "aws_vpc" "default" {
  default = true
}

data "aws_ssm_parameter" "ubuntu_2404" {
  name = "/aws/service/canonical/ubuntu/server/24.04/stable/current/amd64/hvm/ebs-gp3/ami-id"
}

# --- Private S3 bucket (replaces Nexus + stores rates CSV/PDF + backups) ---
resource "aws_s3_bucket" "fx_markets" {
  bucket = var.bucket_name
}

resource "aws_s3_bucket_versioning" "fx_markets" {
  bucket = aws_s3_bucket.fx_markets.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_public_access_block" "fx_markets" {
  bucket                  = aws_s3_bucket.fx_markets.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "fx_markets" {
  bucket = aws_s3_bucket.fx_markets.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

# --- IAM role & instance profile (least-privilege S3 access, no keys on disk) ---
data "aws_iam_policy_document" "ec2_assume_role" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "ec2_s3" {
  name               = "${var.bucket_name}-ec2-role"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume_role.json
}

data "aws_iam_policy_document" "s3_access" {
  statement {
    actions   = ["s3:ListBucket"]
    resources = [aws_s3_bucket.fx_markets.arn]
  }

  statement {
    actions = [
      "s3:GetObject",
      "s3:PutObject",
    ]
    resources = ["${aws_s3_bucket.fx_markets.arn}/*"]
  }
}

resource "aws_iam_role_policy" "s3_access" {
  name   = "fx-markets-s3-policy"
  role   = aws_iam_role.ec2_s3.id
  policy = data.aws_iam_policy_document.s3_access.json
}

resource "aws_iam_instance_profile" "ec2_s3" {
  name = "${var.bucket_name}-instance-profile"
  role = aws_iam_role.ec2_s3.name
}

# --- Security group (ports 22, 8080, 8081 restricted to your IP only) ---
resource "aws_security_group" "fx_host" {
  name        = "fx-markets-v3-sg"
  description = "SSH, Jenkins, and Tomcat access from personal IP only"
  vpc_id      = data.aws_vpc.default.id
}

resource "aws_vpc_security_group_ingress_rule" "ssh" {
  security_group_id = aws_security_group.fx_host.id
  description       = "SSH from personal IP"
  cidr_ipv4         = var.my_ip_cidr
  from_port         = 22
  to_port           = 22
  ip_protocol       = "tcp"
}

resource "aws_vpc_security_group_ingress_rule" "jenkins" {
  security_group_id = aws_security_group.fx_host.id
  description       = "Jenkins UI from personal IP"
  cidr_ipv4         = var.my_ip_cidr
  from_port         = 8080
  to_port           = 8080
  ip_protocol       = "tcp"
}

resource "aws_vpc_security_group_ingress_rule" "tomcat" {
  security_group_id = aws_security_group.fx_host.id
  description       = "Tomcat from personal IP"
  cidr_ipv4         = var.my_ip_cidr
  from_port         = 8081
  to_port           = 8081
  ip_protocol       = "tcp"
}

resource "aws_vpc_security_group_egress_rule" "all_outbound" {
  security_group_id = aws_security_group.fx_host.id
  description       = "Allow outbound traffic"
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

# --- EC2 host (Ubuntu 24.04 LTS, IMDSv2 hop limit 2 for Docker containers) ---
resource "aws_instance" "fx_host" {
  ami                         = data.aws_ssm_parameter.ubuntu_2404.value
  instance_type               = var.instance_type
  key_name                    = var.key_name
  vpc_security_group_ids      = [aws_security_group.fx_host.id]
  iam_instance_profile        = aws_iam_instance_profile.ec2_s3.name
  associate_public_ip_address = true

  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 2
  }

  root_block_device {
    volume_type = "gp3"
    volume_size = 30
    encrypted   = true
  }

  lifecycle {
    # Prevent Terraform from replacing the server when Canonical publishes newer 24.04 AMIs.
    ignore_changes = [ami]
  }

  tags = {
    Name = "fx-markets-v3-host"
  }
}
