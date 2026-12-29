output "ec2_public_ip" {
  description = "Public IPv4 address of the FX Markets v3 EC2 host"
  value       = aws_instance.fx_host.public_ip
}

output "ssh_command" {
  description = "SSH command using your local key file"
  value       = "ssh -i ~/.ssh/${var.key_name}.pem ubuntu@${aws_instance.fx_host.public_ip}"
}

output "s3_bucket_name" {
  description = "Name of the private S3 bucket for WAR releases, rates, and backups"
  value       = aws_s3_bucket.fx_markets.id
}
