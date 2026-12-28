pipeline {
    agent any

    environment {
        IMAGE_NAME     = 'claimflow-app'
        CONTAINER_NAME = 'claimflow'
        HOST_PORT      = '8080'
        // host.docker.internal lets the deployed container reach PostgreSQL & Ollama on Windows
        DB_URL         = 'jdbc:postgresql://host.docker.internal:5432/claimflow'
        DB_USERNAME    = 'postgres'
        OLLAMA_URL     = 'http://host.docker.internal:11434'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Check Ollama') {
            steps {
                     sh "curl -sf ${OLLAMA_URL}/api/tags > /dev/null"
            }
        }

        stage('Build Docker Image') {
            steps {
                sh "docker build -t ${IMAGE_NAME}:${BUILD_NUMBER} -t ${IMAGE_NAME}:latest ."
            }
        }

        stage('Stop Old Container') {
            steps {
                sh "docker rm -f ${CONTAINER_NAME} || true"
            }
        }

        stage('Deploy') {
            steps {
                withCredentials([
                    string(credentialsId: 'claimflow-db-password', variable: 'DB_PASSWORD'),
                    string(credentialsId: 'claimflow-mail-username', variable: 'MAIL_USERNAME'),
                    string(credentialsId: 'claimflow-mail-password', variable: 'MAIL_PASSWORD')
                ]) {
                    sh """
                        docker run -d \
                          --name ${CONTAINER_NAME} \
                          --restart unless-stopped \
                          -p ${HOST_PORT}:8080 \
                          -e DB_URL="${DB_URL}" \
                          -e DB_USERNAME="${DB_USERNAME}" \
                          -e DB_PASSWORD="${DB_PASSWORD}" \
                          -e MAIL_USERNAME="${MAIL_USERNAME}" \
                          -e MAIL_PASSWORD="${MAIL_PASSWORD}" \
                          -e SPRING_AI_OLLAMA_BASE_URL="${OLLAMA_URL}" \
                          ${IMAGE_NAME}:latest
                    """
                }
            }
        }
    }

    post {
        success {
            echo "ClaimFlow deployed! Open http://localhost:${HOST_PORT}"
        }
        failure {
            echo "Pipeline failed. Check console output above."
        }
    }
}