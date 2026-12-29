terraform {
  required_version = "= 1.16.7"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "= 6.74.0"
    }
  }

  # Optional remote state (uncomment later after creating a SEPARATE private S3 state bucket).
  # Keep Terraform state separate from the app's fx-markets data bucket.
  # backend "s3" {
  #   bucket       = "YOUR-TFSTATE-BUCKET-NAME"
  #   key          = "fx-markets-v3/terraform.tfstate"
  #   region       = "ap-south-1"
  #   encrypt      = true
  #   use_lockfile = true
  # }
}

provider "aws" {
  region = var.aws_region

  default_tags {
    tags = {
      Project   = "fx-markets-v3"
      ManagedBy = "terraform"
    }
  }
}
