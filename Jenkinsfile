pipeline {
    agent any

    options {
        buildDiscarder(logRotator(numToKeepStr: '10'))
        disableConcurrentBuilds()
        timeout(time: 15, unit: 'MINUTES')
    }

    environment {
        APP_NAME   = 'fx-markets'
        S3_BUCKET  = 'fx-markets-v3-2026'
        AWS_REGION = 'ap-south-1'
        TOMCAT_URL = 'http://tomcat:8080'
    }

    stages {
        stage('Build & Test') {
            steps {
                dir('app') {
                    sh '''
                        set -eu
                        chmod +x mvnw
                        ./mvnw -B clean package
                        ls -lh target/fx-markets.war
                    '''
                }
            }
            post {
                always {
                    junit allowEmptyResults: false, testResults: 'app/target/surefire-reports/*.xml'
                }
            }
        }

        stage('Archive WAR to S3') {
            steps {
                sh '''
                    set -eu
                    WAR_FILE="app/target/${APP_NAME}.war"
                    WAR_SHA256="$(sha256sum "$WAR_FILE" | awk '{print $1}')"
                    echo "WAR_SHA256=${WAR_SHA256}"

                    aws s3 cp "$WAR_FILE" "s3://${S3_BUCKET}/releases/${APP_NAME}-${BUILD_NUMBER}.war" \
                        --region "${AWS_REGION}" \
                        --content-type "application/java-archive" \
                        --metadata "build-number=${BUILD_NUMBER},sha256=${WAR_SHA256}" \
                        --only-show-errors

                    aws s3 cp "$WAR_FILE" "s3://${S3_BUCKET}/releases/latest.war" \
                        --region "${AWS_REGION}" \
                        --content-type "application/java-archive" \
                        --metadata "build-number=${BUILD_NUMBER},sha256=${WAR_SHA256}" \
                        --only-show-errors
                '''
            }
        }

        stage('Deploy to Tomcat') {
            steps {
                withCredentials([usernamePassword(
                    credentialsId: 'tomcat-deployer',
                    usernameVariable: 'TOMCAT_USER',
                    passwordVariable: 'TOMCAT_PASS'
                )]) {
                    sh '''
                        set +x
                        set -eu
                        WAR_FILE="app/target/${APP_NAME}.war"
                        DEPLOY_URL="${TOMCAT_URL}/manager/text/deploy?path=/${APP_NAME}&update=true"
                        RESP_FILE="$(mktemp)"
                        trap 'rm -f "$RESP_FILE"' EXIT

                        HTTP_CODE="$(printf 'user = "%s:%s"\n' "$TOMCAT_USER" "$TOMCAT_PASS" | \
                            curl -sS -K - -o "$RESP_FILE" -w '%{http_code}' -T "$WAR_FILE" "$DEPLOY_URL")"

                        echo "TOMCAT_DEPLOY_HTTP=${HTTP_CODE}"
                        cat "$RESP_FILE"

                        test "$HTTP_CODE" -eq 200
                        grep -q '^OK -' "$RESP_FILE"
                    '''
                }
            }
        }

        stage('Health & Rates Check') {
            steps {
                sh '''
                    set -eu
                    HEALTH_URL="${TOMCAT_URL}/${APP_NAME}/health"
                    RATES_URL="${TOMCAT_URL}/${APP_NAME}/api/rates"

                    OK=0
                    for i in $(seq 1 20); do
                        BODY="$(curl -fsS --max-time 5 "$HEALTH_URL" || true)"
                        STATUS="$(printf '%s' "$BODY" | jq -r '.status // empty' 2>/dev/null || true)"
                        if [ "$STATUS" = "UP" ]; then
                            echo "HEALTH_CHECK_OK (attempt $i): $BODY"
                            OK=1
                            break
                        fi
                        echo "Waiting for /health (attempt $i/20)..."
                        sleep 3
                    done
                    test "$OK" -eq 1

                    RATES_BODY="$(curl -fsS --max-time 15 "$RATES_URL")"
                    COUNT="$(printf '%s' "$RATES_BODY" | jq '.rates | length')"
                    BUCKET="$(printf '%s' "$RATES_BODY" | jq -r '.bucket')"
                    echo "RATES_API_OK bucket=${BUCKET} pairs=${COUNT}"
                    test "$COUNT" -gt 0
                '''
            }
        }
    }

    post {
        success {
            echo "Pipeline succeeded. App URL: http://16.4.49.176:8081/${APP_NAME}/"
        }
        failure {
            echo "Pipeline failed. Review the failing stage log above."
        }
    }
}
