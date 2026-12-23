FROM python:3.12-slim
WORKDIR /app
COPY server.py forecast.py recommend.py validation.py ./
ENV HOST=0.0.0.0 PORT=8000 PYTHONDONTWRITEBYTECODE=1
USER 65534:65534
EXPOSE 8000
HEALTHCHECK --interval=15s --timeout=3s --start-period=3s \
  CMD python -c "import os,urllib.request; urllib.request.urlopen('http://127.0.0.1:' + os.environ['PORT'] + '/health', timeout=2).close()"
CMD ["python", "server.py"]
