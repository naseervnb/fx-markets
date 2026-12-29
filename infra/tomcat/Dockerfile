FROM tomcat:10.1-jdk21

# Install helper tools (ca-certificates, curl, unzip) for S3 and health checks
RUN apt-get update && apt-get install -y --no-install-recommends \
      ca-certificates \
      curl \
      unzip \
    && rm -rf /var/lib/apt/lists/*

# Install AWS CLI v2 (uses EC2 IAM instance profile via IMDSv2 — no static keys)
RUN curl -fsSL "https://awscli.amazonaws.com/awscli-exe-linux-x86_64.zip" -o /tmp/awscliv2.zip \
    && unzip -q /tmp/awscliv2.zip -d /tmp \
    && /tmp/aws/install \
    && rm -rf /tmp/aws /tmp/awscliv2.zip

# Enable only the Manager app and allow Docker bridge subnets (172.16.0.0/12) for Jenkins deploys
RUN cp -a /usr/local/tomcat/webapps.dist/manager /usr/local/tomcat/webapps/manager \
    && sed -i 's#allow="127\.0\.0\.0/8,::1/128"#allow="127.0.0.0/8,::1/128,172.16.0.0/12"#' \
         /usr/local/tomcat/webapps/manager/META-INF/context.xml \
    && grep -F '172.16.0.0/12' /usr/local/tomcat/webapps/manager/META-INF/context.xml
