FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY server.py .
COPY site/ site/
ENV HOST=0.0.0.0
RUN mkdir /data && chown 65534:65534 /data
ENV FRIENDS_DB=/data/friends.sqlite3
USER 65534:65534
EXPOSE 8080
CMD ["python", "-u", "server.py"]
