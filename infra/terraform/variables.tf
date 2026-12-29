variable "aws_region" {
  description = "AWS region for the FX Markets v3 stack"
  type        = string
  default     = "ap-south-1"
}

variable "bucket_name" {
  description = "Unique name for the private FX Markets S3 bucket (globally unique for standard general-purpose buckets)"
  type        = string
}

variable "my_ip_cidr" {
  description = "Your public IPv4 in CIDR format (e.g. 203.0.113.10/32)"
  type        = string

  validation {
    condition     = can(cidrhost(var.my_ip_cidr, 0)) && var.my_ip_cidr != "0.0.0.0/0"
    error_message = "Set a valid CIDR block and do not use 0.0.0.0/0."
  }
}

variable "key_name" {
  description = "Existing EC2 key pair name for SSH access"
  type        = string
}

variable "instance_type" {
  description = "EC2 instance size"
  type        = string
  default     = "t3.large"
}
